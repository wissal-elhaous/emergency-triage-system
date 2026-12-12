package com.urgences.web;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.evenement.DiffuseurEvenements;
import com.urgences.serveur.Services;
import com.urgences.service.ServiceAffectation;
import com.urgences.service.ServiceAuthentification;
import com.urgences.service.ServiceDossier;
import com.urgences.service.ServiceJournal;
import com.urgences.service.ServiceStatistiques;
import com.urgences.service.ServiceTriage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.cert.X509Certificate;
import java.time.Clock;

import static com.urgences.Fabrique.nouvelleBase;
import static org.junit.jupiter.api.Assertions.*;

/** L'interface servie en HTTPS avec le certificat auto-signé. */
class ServeurWebHttpsTest {

    @TempDir
    Path dossier;

    /** Client de test qui accepte le certificat auto-signé (ce qu'on fait une fois dans le navigateur). */
    private static HttpClient clientAcceptantLeCertificat() throws Exception {
        TrustManager[] confiance = { new X509TrustManager() {
            public void checkClientTrusted(X509Certificate[] c, String a) { }
            public void checkServerTrusted(X509Certificate[] c, String a) { }
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        } };
        SSLContext ssl = SSLContext.getInstance("TLS");
        ssl.init(null, confiance, null);
        return HttpClient.newBuilder().sslContext(ssl).build();
    }

    @Test
    void leCertificatEstCreeUneFoisEtLesEchangesSontChiffres() throws Exception {
        Path certificat = dossier.resolve("donnees/certificat.p12");
        SSLContext ssl = CertificatAutoSigne.contexte(certificat);
        assertTrue(Files.exists(certificat), "créé au premier lancement");
        long taille = Files.size(certificat);
        CertificatAutoSigne.contexte(certificat);
        assertEquals(taille, Files.size(certificat), "réutilisé ensuite");

        BaseDeDonnees bdd = nouvelleBase(dossier);
        Clock horloge = Clock.systemDefaultZone();
        DiffuseurEvenements diffuseur = new DiffuseurEvenements();
        ServiceTriage triage = new ServiceTriage(bdd, diffuseur, horloge);
        ServiceAuthentification auth = new ServiceAuthentification(bdd, 1_000);
        auth.creerAdminSiAbsent("Admin2026!".toCharArray());
        ServeurWeb web = new ServeurWeb(0, new Services(triage, new ServiceAffectation(bdd, triage, diffuseur, horloge),
                auth, new ServiceStatistiques(bdd), new ServiceJournal(bdd), diffuseur,
                new ServiceDossier(bdd, horloge)), ssl);
        web.demarrer();
        try {
            assertTrue(web.estChiffre());
            HttpClient client = clientAcceptantLeCertificat();
            HttpResponse<String> page = client.send(HttpRequest.newBuilder(
                    URI.create("https://localhost:" + web.getPort() + "/")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, page.statusCode());

            HttpResponse<String> connexion = client.send(HttpRequest.newBuilder(
                    URI.create("https://localhost:" + web.getPort() + "/api/commande"))
                    .header("Content-Type", "application/json").header("X-Urgences", "1")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            "{\"commande\":\"CONNEXION\",\"arguments\":[\"admin\",\"Admin2026!\"]}"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, connexion.statusCode());
            String cookie = connexion.headers().firstValue("Set-Cookie").orElseThrow();
            assertTrue(cookie.contains("Secure"), "le cookie ne circule jamais en clair : " + cookie);

            // Un client qui n'a pas accepté le certificat est refusé : la connexion n'est pas en clair.
            assertThrows(Exception.class, () -> HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                    URI.create("https://localhost:" + web.getPort() + "/")).GET().build(),
                    HttpResponse.BodyHandlers.ofString()));
        } finally {
            web.arreter();
        }
    }
}
