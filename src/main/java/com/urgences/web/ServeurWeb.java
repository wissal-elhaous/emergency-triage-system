package com.urgences.web;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.urgences.evenement.Evenement;
import com.urgences.evenement.ObservateurUrgences;
import com.urgences.modele.Utilisateur;
import com.urgences.protocole.Requete;
import com.urgences.serveur.ProcesseurCommandes;
import com.urgences.serveur.Reponse;
import com.urgences.serveur.Services;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import static com.urgences.dao.ConversionSql.texte;

/**
 * Passerelle HTTP entre le navigateur et les services, écrite avec {@code com.sun.net.httpserver}
 * (inclus dans le JDK, ce n'est pas un framework).
 *
 * <table>
 *   <caption>Routes</caption>
 *   <tr><td>{@code POST /api/commande}</td><td>{@code {"commande": "FILE", "arguments": []}} : même
 *       commandes et mêmes contrôles de rôle que le protocole TCP</td></tr>
 *   <tr><td>{@code GET /api/session}</td><td>utilisateur connecté (rechargement de la page)</td></tr>
 *   <tr><td>{@code GET /api/evenements}</td><td>flux Server-Sent Events des notifications</td></tr>
 *   <tr><td>{@code GET /...}</td><td>fichiers de l'interface ({@code src/main/resources/web})</td></tr>
 * </table>
 *
 * <p><b>Sécurité.</b> Jeton de session aléatoire dans un cookie {@code HttpOnly; SameSite=Strict},
 * renouvelé à chaque connexion. Chaque POST doit porter l'en-tête {@code X-Urgences} : un autre
 * site ne peut pas l'ajouter sans autorisation CORS, ce qui bloque les attaques CSRF. Une
 * Content-Security-Policy stricte n'autorise que les scripts et styles du serveur lui-même.</p>
 */
public class ServeurWeb {

    private static final Logger LOG = Logger.getLogger(ServeurWeb.class.getName());

    static final String COOKIE = "urgences_session";
    static final String ENTETE_ANTI_CSRF = "X-Urgences";
    static final long EXPIRATION_MS = 30 * 60 * 1000;
    private static final int TAILLE_MAX_CORPS = 64 * 1024;
    private static final int THREADS = 64;
    private static final String CSP = "default-src 'self'; script-src 'self'; style-src 'self'; "
            + "img-src 'self' data:; font-src 'self'; connect-src 'self'; frame-ancestors 'none'; "
            + "base-uri 'none'; form-action 'self'";

    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html; charset=utf-8",
            "css", "text/css; charset=utf-8",
            "js", "text/javascript; charset=utf-8",
            "svg", "image/svg+xml",
            "woff2", "font/woff2",
            "png", "image/png",
            "ico", "image/x-icon",
            "json", "application/json; charset=utf-8");

    private final int portDemande;
    private final Services services;
    private final Map<String, SessionWeb> sessions = new ConcurrentHashMap<>();
    private final SecureRandom hasard = new SecureRandom();
    private final ExecutorService pool = Executors.newFixedThreadPool(THREADS);
    private final ScheduledExecutorService menage = Executors.newSingleThreadScheduledExecutor();
    private HttpServer serveur;

    /** Contexte TLS si l'interface est servie en HTTPS, sinon {@code null} (HTTP simple). */
    private final javax.net.ssl.SSLContext ssl;

    /** @param port port d'écoute ; 0 = un port libre choisi par le système (tests) */
    public ServeurWeb(int port, Services services) {
        this(port, services, null);
    }

    /** Variante HTTPS : les échanges entre les navigateurs et le serveur sont chiffrés. */
    public ServeurWeb(int port, Services services, javax.net.ssl.SSLContext ssl) {
        this.portDemande = port;
        this.services = services;
        this.ssl = ssl;
    }

    public boolean estChiffre() {
        return ssl != null;
    }

    /** Attributs du cookie de session ; « Secure » en HTTPS, pour qu'il ne circule jamais en clair. */
    private String attributsCookie() {
        return "; Path=/; HttpOnly; SameSite=Strict" + (ssl != null ? "; Secure" : "");
    }

    public synchronized void demarrer() throws IOException {
        if (ssl != null) {
            com.sun.net.httpserver.HttpsServer https =
                    com.sun.net.httpserver.HttpsServer.create(new InetSocketAddress(portDemande), 0);
            https.setHttpsConfigurator(new com.sun.net.httpserver.HttpsConfigurator(ssl));
            serveur = https;
        } else {
            serveur = HttpServer.create(new InetSocketAddress(portDemande), 0);
        }
        serveur.createContext("/api/commande", this::commande);
        serveur.createContext("/api/session", this::session);
        serveur.createContext("/api/evenements", this::evenements);
        serveur.createContext("/api/affichage", this::affichage);
        serveur.createContext("/", this::fichier);
        serveur.setExecutor(pool);
        serveur.start();
        menage.scheduleAtFixedRate(this::supprimerSessionsExpirees, 1, 1, TimeUnit.MINUTES);
        LOG.info("Interface web : " + (ssl != null ? "https" : "http") + "://localhost:" + getPort() + "/");
    }

    public int getPort() {
        return serveur.getAddress().getPort();
    }

    public synchronized void arreter() {
        if (serveur == null) {
            return;
        }
        serveur.stop(0);
        menage.shutdownNow();
        pool.shutdownNow();
        sessions.values().forEach(s -> s.processeur.fermer());
        sessions.clear();
    }

    int nombreSessions() {
        return sessions.size();
    }

    // ------------------------------------------------------------------
    // POST /api/commande
    // ------------------------------------------------------------------

    private void commande(HttpExchange ex) throws IOException {
        try (ex) {
            if (!"POST".equals(ex.getRequestMethod())) {
                erreur(ex, 405, "METHODE_INTERDITE", "Utilisez POST");
                return;
            }
            if (ex.getRequestHeaders().getFirst(ENTETE_ANTI_CSRF) == null) {
                erreur(ex, 403, "INTERDIT", "En-tête " + ENTETE_ANTI_CSRF + " manquant");
                return;
            }
            Requete requete;
            try {
                requete = lireRequete(ex);
            } catch (IllegalArgumentException | ClassCastException e) {
                erreur(ex, 400, "REQUETE_INVALIDE", e.getMessage());
                return;
            }

            String commande = requete.commande();
            SessionWeb session = sessionDe(ex);

            if (commande.equals("CONNEXION")) {
                // Nouvelle session à chaque connexion (évite la fixation de session)
                if (session != null) {
                    fermerSession(session);
                }
                SessionWeb nouvelle = new SessionWeb(nouveauJeton(), new ProcesseurCommandes(services, null));
                Reponse r = nouvelle.processeur.traiter(requete);
                if (r.ok()) {
                    sessions.put(nouvelle.jeton, nouvelle);
                    ex.getResponseHeaders().add("Set-Cookie", COOKIE + "=" + nouvelle.jeton
                            + attributsCookie());
                }
                repondre(ex, r);
                return;
            }

            if (session == null) {
                erreur(ex, 401, "NON_AUTHENTIFIE", "Session expirée : reconnectez-vous");
                return;
            }
            session.toucher();
            Reponse r = session.processeur.traiter(requete);
            if (commande.equals("DECONNEXION")) {
                fermerSession(session);
                ex.getResponseHeaders().add("Set-Cookie", COOKIE + "=" + attributsCookie() + "; Max-Age=0");
            }
            repondre(ex, r);
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Erreur dans /api/commande", e);
        }
    }

    @SuppressWarnings("unchecked")
    private Requete lireRequete(HttpExchange ex) throws IOException {
        byte[] corps;
        try (InputStream in = ex.getRequestBody()) {
            corps = in.readNBytes(TAILLE_MAX_CORPS + 1);
        }
        if (corps.length > TAILLE_MAX_CORPS) {
            throw new IllegalArgumentException("Requête trop volumineuse");
        }
        Object json = Json.lire(new String(corps, StandardCharsets.UTF_8));
        if (!(json instanceof Map<?, ?> m) || !(m.get("commande") instanceof String commande)) {
            throw new IllegalArgumentException("Objet {\"commande\": ..., \"arguments\": [...]} attendu");
        }
        List<String> arguments = new ArrayList<>();
        Object args = m.get("arguments");
        if (args != null) {
            for (Object a : (List<Object>) args) {
                arguments.add(a == null ? "" : a.toString());
            }
        }
        return new Requete(0, commande.toUpperCase(), arguments);
    }

    private void repondre(HttpExchange ex, Reponse r) throws IOException {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("ok", r.ok());
        if (r.ok()) {
            if (r.estListe()) {
                json.put("lignes", r.lignes());
            } else {
                json.put("donnees", r.donnees());
            }
            envoyerJson(ex, 200, json);
        } else {
            json.put("code", r.code());
            json.put("message", r.message());
            envoyerJson(ex, statut(r.code()), json);
        }
    }

    /** Code HTTP correspondant à chaque code d'erreur du protocole. */
    static int statut(String code) {
        return switch (code) {
            case "REQUETE_INVALIDE" -> 400;
            case "NON_AUTHENTIFIE", "IDENTIFIANTS_INVALIDES" -> 401;
            case "INTERDIT" -> 403;
            case "INTROUVABLE" -> 404;
            case "ETAT_INVALIDE", "AUCUN_PATIENT", "AUCUN_BOX", "DEJA_EXISTANT" -> 409;
            default -> 500;
        };
    }

    // ------------------------------------------------------------------
    // GET /api/session
    // ------------------------------------------------------------------

    private void session(HttpExchange ex) throws IOException {
        try (ex) {
            SessionWeb s = sessionDe(ex);
            Utilisateur u = s == null ? null : s.processeur.utilisateur();
            // Pas d'erreur s'il n'y a pas de session : c'est le cas normal au premier chargement.
            Map<String, Object> json = new LinkedHashMap<>();
            json.put("ok", true);
            // Heure du serveur : le navigateur s'y cale. Tous les horodatages viennent du serveur,
            // les durées d'attente doivent donc être calculées avec SA pendule, pas celle du poste.
            json.put("maintenant", texte(java.time.LocalDateTime.now()));
            if (u == null) {
                json.put("donnees", null);
                envoyerJson(ex, 200, json);
                return;
            }
            s.toucher();
            json.put("donnees", List.of(u.getId(), u.getRole(), u.getNom(), u.getPrenom()));
            envoyerJson(ex, 200, json);
        }
    }

    // ------------------------------------------------------------------
    // GET /api/affichage (écran de la salle d'attente, sans connexion)
    // ------------------------------------------------------------------

    /**
     * Données anonymes pour l'écran de la salle d'attente : uniquement des numéros de passage,
     * des heures et des noms de boxes. Aucun nom, motif, niveau de tri ni filière n'est exposé,
     * car cette page est visible de tous et ne demande pas de connexion.
     */
    private void affichage(HttpExchange ex) throws IOException {
        try (ex) {
            if (!"GET".equals(ex.getRequestMethod())) {
                erreur(ex, 405, "REQUETE_INVALIDE", "Méthode non autorisée");
                return;
            }
            try {
                List<Map<String, Object>> appels = new ArrayList<>();
                for (var a : services.affectation().appelsEnCours()) {
                    Map<String, Object> l = new LinkedHashMap<>();
                    l.put("numero", a.passage().getId());
                    l.put("box", a.box().getNom());
                    l.put("heure", texte(a.passage().getDatePriseEnCharge()));
                    appels.add(l);
                }
                List<Map<String, Object>> attente = new ArrayList<>();
                List<com.urgences.modele.Passage> enAttente = new ArrayList<>(services.triage().patientsATrier());
                enAttente.addAll(services.triage().fileTriee());
                enAttente.sort(java.util.Comparator.comparingLong(com.urgences.modele.Passage::getId));
                for (var p : enAttente) {
                    Map<String, Object> l = new LinkedHashMap<>();
                    l.put("numero", p.getId());
                    l.put("arrivee", texte(p.getDateArrivee()));
                    attente.add(l);
                }
                long nombre = 0;
                long minutes = 0;
                for (var st : services.statistiques().parNiveau(java.time.LocalDate.now())) {
                    nombre += st.nombrePrisEnCharge();
                    minutes += st.attenteMoyenne().toMinutes() * st.nombrePrisEnCharge();
                }
                Map<String, Object> json = new LinkedHashMap<>();
                json.put("ok", true);
                json.put("maintenant", texte(java.time.LocalDateTime.now()));
                json.put("appels", appels);
                json.put("attente", attente);
                json.put("attenteMoyenne", nombre == 0 ? null : minutes / nombre);
                envoyerJson(ex, 200, json);
            } catch (java.sql.SQLException e) {
                LOG.log(Level.WARNING, "Écran d'affichage", e);
                erreur(ex, 500, "ERREUR_SERVEUR", "Données momentanément indisponibles");
            }
        }
    }

    // ------------------------------------------------------------------
    // GET /api/evenements (Server-Sent Events)
    // ------------------------------------------------------------------

    /**
     * Garde la réponse HTTP ouverte et y écrit chaque événement au format SSE.
     * L'observateur ne fait que déposer l'événement dans une file : le thread qui publie
     * n'est jamais bloqué par un navigateur lent. Ce thread-ci la vide et écrit sur le réseau.
     */
    private void evenements(HttpExchange ex) throws IOException {
        SessionWeb s = sessionDe(ex);
        if (s == null || !s.connectee()) {
            try (ex) {
                erreur(ex, 401, "NON_AUTHENTIFIE", "Aucune session");
            }
            return;
        }
        BlockingQueue<Evenement> file = new LinkedBlockingQueue<>(1000);
        ObservateurUrgences observateur = file::offer;
        services.diffuseur().abonner(observateur);
        try (ex) {
            Headers h = ex.getResponseHeaders();
            h.set("Content-Type", "text/event-stream; charset=utf-8");
            h.set("Cache-Control", "no-store");
            h.set("X-Accel-Buffering", "no");
            ex.sendResponseHeaders(200, 0);
            OutputStream sortie = ex.getResponseBody();
            ecrire(sortie, "retry: 3000\n\n");
            while (sessions.containsKey(s.jeton) && s.connectee()) {
                Evenement e = file.poll(15, TimeUnit.SECONDS);
                if (e == null) {
                    ecrire(sortie, ": ping\n\n");        // garde la connexion ouverte
                    continue;
                }
                Map<String, Object> donnees = new LinkedHashMap<>();
                donnees.put("type", e.type());
                donnees.put("passageId", e.passageId());
                donnees.put("date", texte(e.date()));
                ecrire(sortie, "event: urgences\ndata: " + Json.ecrire(donnees) + "\n\n");
            }
        } catch (IOException | InterruptedException fin) {
            // navigateur fermé ou serveur arrêté
        } finally {
            services.diffuseur().desabonner(observateur);
        }
    }

    private static void ecrire(OutputStream sortie, String texte) throws IOException {
        sortie.write(texte.getBytes(StandardCharsets.UTF_8));
        sortie.flush();
    }

    // ------------------------------------------------------------------
    // Fichiers de l'interface
    // ------------------------------------------------------------------

    private void fichier(HttpExchange ex) throws IOException {
        try (ex) {
            if (!"GET".equals(ex.getRequestMethod()) && !"HEAD".equals(ex.getRequestMethod())) {
                erreur(ex, 405, "METHODE_INTERDITE", "Méthode non autorisée");
                return;
            }
            String chemin = ex.getRequestURI().getPath();
            if (chemin.equals("/")) {
                chemin = "/index.html";
            } else if (chemin.equals("/affichage")) {
                chemin = "/affichage.html";       // écran de la salle d'attente
            }
            // Refuse toute tentative de sortir du dossier web (« .. », chemins bizarres)
            if (chemin.contains("..") || chemin.contains("//") || !chemin.matches("[/A-Za-z0-9._-]+")) {
                erreur(ex, 404, "INTROUVABLE", "Fichier introuvable");
                return;
            }
            String extension = chemin.substring(chemin.lastIndexOf('.') + 1);
            String type = TYPES.get(extension);
            byte[] contenu = null;
            if (type != null) {
                try (InputStream in = ServeurWeb.class.getResourceAsStream("/web" + chemin)) {
                    if (in != null) {
                        contenu = in.readAllBytes();
                    }
                }
            }
            if (contenu == null) {
                erreur(ex, 404, "INTROUVABLE", "Fichier introuvable");
                return;
            }
            Headers h = ex.getResponseHeaders();
            enTetesSecurite(h);
            h.set("Content-Type", type);
            h.set("Cache-Control", extension.equals("woff2") ? "max-age=604800" : "no-cache");
            if ("HEAD".equals(ex.getRequestMethod())) {
                ex.sendResponseHeaders(200, -1);
            } else {
                ex.sendResponseHeaders(200, contenu.length);
                ex.getResponseBody().write(contenu);
            }
        }
    }

    // ------------------------------------------------------------------
    // Outils
    // ------------------------------------------------------------------

    private SessionWeb sessionDe(HttpExchange ex) {
        String cookies = ex.getRequestHeaders().getFirst("Cookie");
        if (cookies == null) {
            return null;
        }
        for (String c : cookies.split(";")) {
            String[] kv = c.trim().split("=", 2);
            if (kv.length == 2 && kv[0].equals(COOKIE)) {
                SessionWeb s = sessions.get(kv[1]);
                if (s != null && s.expiree(EXPIRATION_MS)) {
                    fermerSession(s);
                    return null;
                }
                return s;
            }
        }
        return null;
    }

    private String nouveauJeton() {
        byte[] octets = new byte[32];
        hasard.nextBytes(octets);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
    }

    private void fermerSession(SessionWeb s) {
        sessions.remove(s.jeton);
        s.processeur.fermer();
    }

    private void supprimerSessionsExpirees() {
        for (SessionWeb s : sessions.values()) {
            if (s.expiree(EXPIRATION_MS)) {
                fermerSession(s);
            }
        }
    }

    private static void enTetesSecurite(Headers h) {
        h.set("Content-Security-Policy", CSP);
        h.set("X-Content-Type-Options", "nosniff");
        h.set("Referrer-Policy", "no-referrer");
        h.set("X-Frame-Options", "DENY");
    }

    private static void erreur(HttpExchange ex, int statut, String code, String message) throws IOException {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("ok", false);
        json.put("code", code);
        json.put("message", message);
        envoyerJson(ex, statut, json);
    }

    private static void envoyerJson(HttpExchange ex, int statut, Object json) throws IOException {
        byte[] octets = Json.ecrire(json).getBytes(StandardCharsets.UTF_8);
        Headers h = ex.getResponseHeaders();
        enTetesSecurite(h);
        h.set("Content-Type", "application/json; charset=utf-8");
        h.set("Cache-Control", "no-store");
        ex.sendResponseHeaders(statut, octets.length);
        ex.getResponseBody().write(octets);
    }
}
