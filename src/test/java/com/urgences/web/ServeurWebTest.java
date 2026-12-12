package com.urgences.web;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.evenement.DiffuseurEvenements;
import com.urgences.modele.Administrateur;
import com.urgences.modele.Role;
import com.urgences.serveur.Services;
import com.urgences.service.ServiceAffectation;
import com.urgences.service.ServiceAuthentification;
import com.urgences.service.ServiceDossier;
import com.urgences.service.ServiceJournal;
import com.urgences.service.ServiceStatistiques;
import com.urgences.service.ServiceTriage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static com.urgences.Fabrique.nouvelleBase;
import static org.junit.jupiter.api.Assertions.*;

/** La passerelle web, interrogée comme le ferait le navigateur. */
class ServeurWebTest {

    @TempDir
    Path dossier;

    private ServeurWeb web;
    private DiffuseurEvenements diffuseur;

    @BeforeEach
    void demarrer() throws Exception {
        BaseDeDonnees bdd = nouvelleBase(dossier);
        Clock horloge = Clock.systemDefaultZone();
        diffuseur = new DiffuseurEvenements();
        ServiceTriage triage = new ServiceTriage(bdd, diffuseur, horloge);
        ServiceAuthentification auth = new ServiceAuthentification(bdd, 1_000);
        auth.creerAdminSiAbsent("Admin2026!".toCharArray());
        Administrateur admin = (Administrateur) auth.connecter("admin", "Admin2026!".toCharArray());
        auth.creerUtilisateur(admin, "ioa", "Infirmiere1".toCharArray(), Role.INFIRMIER, "MARTIN", "Sophie");
        auth.creerUtilisateur(admin, "doc", "Medecin123".toCharArray(), Role.MEDECIN, "BENALI", "Karim");
        web = new ServeurWeb(0, new Services(triage, new ServiceAffectation(bdd, triage, diffuseur, horloge),
                auth, new ServiceStatistiques(bdd), new ServiceJournal(bdd), diffuseur, new ServiceDossier(bdd, horloge)));
        web.demarrer();
    }

    @AfterEach
    void arreter() {
        web.arreter();
    }

    /** Un « navigateur » : client HTTP qui garde ses cookies. */
    private HttpClient navigateur() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager()).connectTimeout(Duration.ofSeconds(5)).build();
    }

    private URI uri(String chemin) {
        return URI.create("http://localhost:" + web.getPort() + chemin);
    }

    private HttpResponse<String> commande(HttpClient c, String commande, Object... args) throws Exception {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < args.length; i++) {
            sb.append(i > 0 ? "," : "").append(Json.ecrire(String.valueOf(args[i])));
        }
        String corps = "{\"commande\":" + Json.ecrire(commande) + ",\"arguments\":" + sb + "]}";
        return c.send(HttpRequest.newBuilder(uri("/api/commande"))
                .header("Content-Type", "application/json").header("X-Urgences", "1")
                .POST(HttpRequest.BodyPublishers.ofString(corps)).build(), HttpResponse.BodyHandlers.ofString());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> json(HttpResponse<String> r) {
        return (Map<String, Object>) Json.lire(r.body());
    }

    @Test
    void laConnexionDeposeUnCookieHttpOnly() throws Exception {
        HttpResponse<String> r = commande(navigateur(), "CONNEXION", "ioa", "Infirmiere1");
        assertEquals(200, r.statusCode());
        assertEquals(List.of(2L, "INFIRMIER", "MARTIN", "Sophie"), json(r).get("donnees"));
        String cookie = r.headers().firstValue("Set-Cookie").orElseThrow();
        assertTrue(cookie.startsWith(ServeurWeb.COOKIE + "="));
        assertTrue(cookie.contains("HttpOnly") && cookie.contains("SameSite=Strict"));
    }

    @Test
    void sansSessionLesCommandesSontRefusees() throws Exception {
        HttpResponse<String> r = commande(navigateur(), "FILE");
        assertEquals(401, r.statusCode());
        assertEquals("NON_AUTHENTIFIE", json(r).get("code"));
        assertEquals(401, commande(navigateur(), "CONNEXION", "ioa", "faux").statusCode());
    }

    @Test
    void sansEnTeteAntiCsrfLaRequeteEstRefusee() throws Exception {
        HttpClient c = navigateur();
        commande(c, "CONNEXION", "ioa", "Infirmiere1");
        HttpResponse<String> r = c.send(HttpRequest.newBuilder(uri("/api/commande"))
                .POST(HttpRequest.BodyPublishers.ofString("{\"commande\":\"FILE\"}")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(403, r.statusCode());
    }

    @Test
    void lEcranDeLaSalleDAttenteNAfficheQueDesNumeros() throws Exception {
        HttpClient ioa = navigateur();
        HttpClient doc = navigateur();
        commande(ioa, "CONNEXION", "ioa", "Infirmiere1");
        commande(doc, "CONNEXION", "doc", "Medecin123");
        String premier = String.valueOf(((List<?>) json(commande(ioa, "ARRIVEE", "Dupont", "Marie", "", "F",
                "Brûlure")).get("donnees")).get(0));
        commande(ioa, "TRIER", premier, 3);
        String second = String.valueOf(((List<?>) json(commande(ioa, "ARRIVEE", "Tazi", "Omar", "", "M",
                "Toux")).get("donnees")).get(0));
        commande(doc, "APPELER_SUIVANT");

        // Sans aucune connexion : c'est l'écran de la télévision.
        HttpResponse<String> r = navigateur().send(HttpRequest.newBuilder(uri("/api/affichage")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, r.statusCode());
        Map<?, ?> d = (Map<?, ?>) Json.lire(r.body());
        List<?> appels = (List<?>) d.get("appels");
        assertEquals(1, appels.size());
        assertEquals(premier, String.valueOf(((Map<?, ?>) appels.get(0)).get("numero")));
        assertEquals("Box 1", ((Map<?, ?>) appels.get(0)).get("box"));
        assertEquals(second, String.valueOf(((Map<?, ?>) ((List<?>) d.get("attente")).get(0)).get("numero")));
        for (String secret : List.of("Dupont", "DUPONT", "Tazi", "TAZI", "Brûlure", "Toux", "niveau")) {
            assertFalse(r.body().contains(secret), "aucune donnée personnelle : " + secret);
        }
        assertEquals(200, navigateur().send(HttpRequest.newBuilder(uri("/affichage")).GET().build(),
                HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    @Test
    void parcoursCompletParLeNavigateur() throws Exception {
        HttpClient ioa = navigateur();
        HttpClient doc = navigateur();
        commande(ioa, "CONNEXION", "ioa", "Infirmiere1");
        commande(doc, "CONNEXION", "doc", "Medecin123");

        String id = String.valueOf(((List<?>) json(commande(ioa, "ARRIVEE", "Dupont", "Marie", "", "F",
                "Brûlure | avant-bras")).get("donnees")).get(0));
        assertEquals(200, commande(ioa, "TRIER", id, 2).statusCode());

        List<?> file = (List<?>) json(commande(doc, "FILE")).get("lignes");
        assertEquals(1, file.size());
        assertEquals("Brûlure | avant-bras", ((List<?>) file.get(0)).get(6));

        assertEquals(403, commande(ioa, "APPELER_SUIVANT").statusCode(), "rôle vérifié");
        assertEquals("Box 1", ((List<?>) json(commande(doc, "APPELER_SUIVANT")).get("donnees")).get(1));
        assertEquals(409, commande(doc, "APPELER_SUIVANT").statusCode(), "file vide");
        assertEquals(200, commande(doc, "CLOTURER", id, "2", "DOMICILE").statusCode());
    }

    @Test
    void laSessionSurvitAuRechargementPuisSeFerme() throws Exception {
        HttpClient c = navigateur();
        commande(c, "CONNEXION", "doc", "Medecin123");
        HttpResponse<String> s = c.send(HttpRequest.newBuilder(uri("/api/session")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, s.statusCode());
        assertEquals("MEDECIN", ((List<?>) json(s).get("donnees")).get(1));

        commande(c, "DECONNEXION");
        assertEquals(0, web.nombreSessions());
        HttpResponse<String> apres = c.send(HttpRequest.newBuilder(uri("/api/session")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertNull(json(apres).get("donnees"));
        assertEquals(401, commande(c, "FILE").statusCode());
    }

    @Test
    void leFluxSseRecoitLesNotifications() throws Exception {
        HttpClient doc = navigateur();
        HttpClient ioa = navigateur();
        commande(doc, "CONNEXION", "doc", "Medecin123");
        commande(ioa, "CONNEXION", "ioa", "Infirmiere1");

        HttpResponse<InputStream> flux = doc.send(HttpRequest.newBuilder(uri("/api/evenements")).build(),
                HttpResponse.BodyHandlers.ofInputStream());
        assertEquals("text/event-stream; charset=utf-8", flux.headers().firstValue("Content-Type").orElseThrow());
        BlockingQueue<String> lignes = new LinkedBlockingQueue<>();
        Thread lecteur = new Thread(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(flux.body(), StandardCharsets.UTF_8))) {
                String l;
                while ((l = in.readLine()) != null) {
                    if (l.startsWith("data:")) {
                        lignes.add(l);
                    }
                }
            } catch (Exception fin) {
                // fermé
            }
        });
        lecteur.setDaemon(true);
        lecteur.start();

        long limite = System.currentTimeMillis() + 3000;
        while (diffuseur.nombreObservateurs() < 1 && System.currentTimeMillis() < limite) {
            Thread.sleep(20);
        }
        commande(ioa, "ARRIVEE", "Dupont", "Marie", "", "", "chute");
        String l = lignes.poll(5, TimeUnit.SECONDS);
        assertNotNull(l, "notification reçue");
        assertTrue(l.contains("\"type\":\"ARRIVEE\""), l);
    }

    @Test
    void lesFichiersDeLInterfaceSontServisAvecUneCsp() throws Exception {
        HttpResponse<String> r = navigateur().send(HttpRequest.newBuilder(uri("/")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, r.statusCode());
        assertTrue(r.headers().firstValue("Content-Type").orElseThrow().startsWith("text/html"));
        assertTrue(r.headers().firstValue("Content-Security-Policy").orElseThrow().contains("script-src 'self'"));
        assertEquals("nosniff", r.headers().firstValue("X-Content-Type-Options").orElseThrow());
    }

    @Test
    void onNePeutPasSortirDuDossierWeb() throws Exception {
        HttpClient c = navigateur();
        for (String chemin : new String[]{"/../db/schema.sql", "/%2e%2e/db/schema.sql", "/db/schema.sql",
                "/inexistant.js"}) {
            HttpResponse<String> r = c.send(HttpRequest.newBuilder(uri(chemin)).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(404, r.statusCode(), chemin);
        }
    }

    @Test
    void lesCodesHttpSuiventLesErreursMetier() {
        assertEquals(400, ServeurWeb.statut("REQUETE_INVALIDE"));
        assertEquals(403, ServeurWeb.statut("INTERDIT"));
        assertEquals(409, ServeurWeb.statut("AUCUN_BOX"));
        assertEquals(500, ServeurWeb.statut("ERREUR_INTERNE"));
    }
}
