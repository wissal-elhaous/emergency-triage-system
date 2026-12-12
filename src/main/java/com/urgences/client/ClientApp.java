package com.urgences.client;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.stage.Stage;

/**
 * Application JavaFX. Lancement : {@code mvn javafx:run}
 * (ou la classe {@link Lanceur} depuis l'IDE).
 */
public class ClientApp extends Application {

    private Stage fenetre;
    private Scene scene;
    private Ecran ecranCourant;
    private ConnexionServeur serveur;

    @Override
    public void start(Stage stage) {
        fenetre = stage;
        scene = new Scene(new javafx.scene.layout.Pane(), 1200, 760);
        scene.getStylesheets().add(ClientApp.class.getResource("/client/style.css").toExternalForm());
        stage.setTitle("Urgences — Gestion du service");
        stage.setScene(scene);
        stage.setMinWidth(980);
        stage.setMinHeight(620);
        afficherConnexion();
        stage.show();
    }

    private void afficher(Ecran ecran) {
        if (ecranCourant != null) {
            ecranCourant.fermer();
        }
        ecranCourant = ecran;
        scene.setRoot(ecran.racine());
    }

    private void afficherConnexion() {
        afficher(new EcranConnexion(this::ouvrirSession));
    }

    private void ouvrirSession(ConnexionServeur connexion, Session session) {
        if (session.role().equals("AGENT_ACCUEIL")) {
            // Le poste d'accueil administratif n'existe que dans l'interface web.
            connexion.requete("DECONNEXION").whenComplete((r, e) -> connexion.close());
            Ui.alerte("Le poste d'accueil administratif s'utilise dans le navigateur : http://localhost:8095/");
            return;
        }
        serveur = connexion;
        serveur.surPerteDeConnexion(() -> Platform.runLater(() -> {
            fermerConnexion();
            afficherConnexion();
            Ui.alerte("La connexion au serveur a été perdue. Reconnectez-vous.");
        }));
        Runnable deconnexion = this::deconnecter;
        afficher(switch (session.role()) {
            case "INFIRMIER" -> new EcranInfirmier(serveur, session, deconnexion);
            case "MEDECIN"   -> new EcranMedecin(serveur, session, deconnexion);
            case "ADMIN"     -> new EcranAdministrateur(serveur, session, deconnexion);
            default -> throw new IllegalStateException("Rôle inconnu : " + session.role());
        });
        fenetre.setTitle("Urgences — " + session.nomComplet());
    }

    private void deconnecter() {
        if (serveur != null) {
            ConnexionServeur c = serveur;
            c.requete("DECONNEXION").whenComplete((r, e) -> c.close());
            serveur = null;
        }
        afficherConnexion();
        fenetre.setTitle("Urgences — Gestion du service");
    }

    private void fermerConnexion() {
        if (serveur != null) {
            serveur.close();
            serveur = null;
        }
    }

    @Override
    public void stop() {
        if (ecranCourant != null) {
            ecranCourant.fermer();
        }
        fermerConnexion();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
