package com.urgences.serveur;

import com.urgences.modele.Administrateur;
import com.urgences.modele.Filiere;
import com.urgences.modele.Role;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.evenement.DiffuseurEvenements;
import com.urgences.protocole.Protocole;
import com.urgences.service.ServiceAffectation;
import com.urgences.service.ServiceAuthentification;
import com.urgences.service.ServiceDossier;
import com.urgences.service.ServiceJournal;
import com.urgences.service.ServiceStatistiques;
import com.urgences.service.ServiceTriage;
import com.urgences.web.ServeurWeb;

import java.io.Console;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.EnumSet;

/**
 * Point d'entrée du serveur.
 *
 * <pre>
 *   mvn compile exec:java                                  (TCP 5050, web 8080, base urgences.db)
 *   mvn compile exec:java -Dexec.args="6000 /chemin/urgences.db 9090"
 * </pre>
 *
 * <p>Au premier lancement, le compte « admin » est créé. Son mot de passe est pris dans la
 * variable d'environnement {@code URGENCES_ADMIN_MDP}, sinon demandé dans la console,
 * sinon généré aléatoirement et affiché une seule fois.</p>
 */
public final class ServeurMain {

    private ServeurMain() { }

    public static void main(String[] args) throws Exception {
        try {
            demarrer(args);
        } catch (java.net.BindException e) {
            System.exit(1);                             // message déjà affiché
        }
    }

    /**
     * Démarre les deux serveurs et rend la main (ils tournent dans leurs propres fils).
     * Utilisé tel quel par {@link Lanceur}, la fenêtre de l'application.
     *
     * @throws java.net.BindException si le port web est déjà pris
     */
    public static void demarrer(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : Protocole.PORT_PAR_DEFAUT;
        String fichier = args.length > 1 ? args[1] : "urgences.db";
        int portWeb = args.length > 2 ? Integer.parseInt(args[2]) : 8080;

        BaseDeDonnees bdd = new BaseDeDonnees(fichier);
        bdd.initialiserSchema();

        Clock horloge = Clock.systemDefaultZone();
        DiffuseurEvenements diffuseur = new DiffuseurEvenements();
        ServiceTriage triage = new ServiceTriage(bdd, diffuseur, horloge);
        ServiceAuthentification auth = new ServiceAuthentification(bdd);
        Services services = new Services(
                triage,
                new ServiceAffectation(bdd, triage, diffuseur, horloge),
                auth,
                new ServiceStatistiques(bdd),
                new ServiceJournal(bdd),
                diffuseur,
                new ServiceDossier(bdd, horloge));

        creerAdminSiBesoin(auth);
        String mdpAdmin = parametre("URGENCES_ADMIN_MDP");
        if (parametre("URGENCES_DONNEES_DEMO") != null && mdpAdmin != null
                && DonneesDemonstration.remplirSiVide(bdd, auth, mdpAdmin.toCharArray())) {
            System.out.println("Base de démonstration créée : 10 comptes et 14 patients fictifs.");
        }
        triage.recharger();
        System.out.println(triage.tailleFile() + " patient(s) en attente rechargé(s) depuis " + fichier);

        // Le serveur TCP ne sert qu'au client JavaFX : si son port est pris, on continue sans lui.
        ServeurUrgences serveur = new ServeurUrgences(port, services);
        boolean tcpDemarre = true;
        try {
            serveur.demarrer();
        } catch (java.net.BindException e) {
            tcpDemarre = false;
            System.out.println("ATTENTION : le port " + port + " est déjà utilisé (une autre fenêtre du serveur"
                    + " est peut-être ouverte). Le client JavaFX ne pourra pas se connecter ;"
                    + " l'interface web fonctionne normalement.");
        }

        // HTTPS si la variable URGENCES_HTTPS donne le fichier du certificat (créé au premier lancement).
        String certificat = parametre("URGENCES_HTTPS");
        ServeurWeb web;
        if (certificat != null && !certificat.isBlank()) {
            web = new ServeurWeb(portWeb, services,
                    com.urgences.web.CertificatAutoSigne.contexte(java.nio.file.Path.of(certificat)));
            System.out.println("Connexion chiffrée (HTTPS). À la première visite de chaque adresse, le navigateur"
                    + " signale un certificat non reconnu : choisissez « Paramètres avancés » puis « Continuer ».");
        } else {
            web = new ServeurWeb(portWeb, services);
        }
        try {
            web.demarrer();
        } catch (java.net.BindException e) {
            System.out.println();
            System.out.println("ERREUR : le port " + portWeb + " est déjà utilisé. Fermez les autres fenêtres du"
                    + " serveur (ou le logiciel qui utilise ce port), puis relancez.");
            if (tcpDemarre) {
                serveur.arreter();
            }
            throw e;
        }
        System.out.println();
        System.out.println("Serveur prêt : ouvrez " + (web.estChiffre() ? "https" : "http") + "://localhost:"
                + web.getPort() + "/ dans le navigateur"
                + (tcpDemarre ? " (clients JavaFX : port " + serveur.getPort() + ")" : "")
                + ". Ctrl+C pour arrêter.");
        final boolean arreterTcp = tcpDemarre;

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                web.arreter();
                if (arreterTcp) {
                    serveur.arreter();
                }
            } catch (Exception e) {
                System.err.println("Arrêt incomplet : " + e.getMessage());
            }
        }));
    }

    private static void creerAdminSiBesoin(ServiceAuthentification auth) throws Exception {
        if (auth.adminExiste()) {
            return;
        }
        String variable = parametre("URGENCES_ADMIN_MDP");
        if (variable != null && !variable.isBlank()) {
            auth.creerAdminSiAbsent(variable.toCharArray());
            creerComptesDemonstration(auth, variable.toCharArray());
            return;
        }
        Console console = System.console();
        if (console != null) {
            System.out.println("Premier lancement : choisissez le mot de passe du compte « admin ».");
            while (true) {
                char[] mdp = console.readPassword("Mot de passe (8 caractères minimum) : ");
                if (mdp == null) {
                    break;                                  // entrée fermée : on génère un mot de passe
                }
                if (mdp.length < ServiceAuthentification.LONGUEUR_MIN_MDP) {
                    System.out.println("Trop court, recommencez.");
                    continue;
                }
                char[] confirmation = console.readPassword("Confirmez le mot de passe : ");
                if (confirmation == null || !java.util.Arrays.equals(mdp, confirmation)) {
                    System.out.println("Les deux saisies sont différentes, recommencez.");
                    continue;
                }
                auth.creerAdminSiAbsent(mdp);
                System.out.println("Compte « admin » créé.");
                return;
            }
        }
        // Pas de console (lancement depuis un IDE) : mot de passe aléatoire, affiché une seule fois.
        char[] mdp = genererMotDePasse();
        String affichable = new String(mdp);
        auth.creerAdminSiAbsent(mdp);
        System.out.println("Compte « admin » créé. Mot de passe (à noter, il ne sera plus affiché) : " + affichable);
    }

    /**
     * Sur une base neuve, si URGENCES_COMPTES_DEMO est défini (scripts de démonstration),
     * crée les trois comptes de test pour ne pas avoir à les saisir à chaque installation.
     */
    private static void creerComptesDemonstration(ServiceAuthentification auth, char[] mdpAdmin) {
        if (parametre("URGENCES_COMPTES_DEMO") == null || parametre("URGENCES_DONNEES_DEMO") != null) {
            return;                         // la base de démonstration complète crée elle-même les comptes
        }
        try {
            Administrateur admin = (Administrateur) auth.connecter("admin", mdpAdmin);
            auth.creerUtilisateur(admin, "accueil", "Accueil123".toCharArray(), Role.AGENT_ACCUEIL, "IDRISSI", "Leila");
            auth.creerUtilisateur(admin, "ioa", "Infirmiere1".toCharArray(), Role.INFIRMIER, "MARTIN", "Sophie");
            auth.creerUtilisateur(admin, "doc", "Medecin123".toCharArray(), Role.MEDECIN, "BENALI", "Karim",
                    EnumSet.of(Filiere.MEDECINE, Filiere.PEDIATRIE));
            auth.creerUtilisateur(admin, "doc2", "Medecin456".toCharArray(), Role.MEDECIN, "EL FASSI", "Amine",
                    EnumSet.of(Filiere.TRAUMATOLOGIE, Filiere.CIRCUIT_COURT));
            System.out.println("Comptes de démonstration créés : accueil / Accueil123, ioa / Infirmiere1,"
                    + " doc / Medecin123 (médecine, pédiatrie), doc2 / Medecin456 (traumatologie, circuit court)");
        } catch (Exception e) {
            System.out.println("Comptes de démonstration non créés : " + e.getMessage());
        }
    }

    /** Réglage lu dans les propriétés Java (posées par {@link Lanceur}), sinon dans l'environnement. */
    static String parametre(String nom) {
        String valeur = System.getProperty(nom);
        return valeur != null ? valeur : System.getenv(nom);
    }

    private static char[] genererMotDePasse() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
        SecureRandom hasard = new SecureRandom();
        char[] mdp = new char[14];
        for (int i = 0; i < mdp.length; i++) {
            mdp[i] = alphabet.charAt(hasard.nextInt(alphabet.length()));
        }
        return mdp;
    }
}
