package com.urgences.client;

import com.urgences.protocole.Protocole;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

/** Saisie du serveur, du login et du mot de passe. */
public class EcranConnexion implements Ecran {

    private final StackPane racine;
    private final TextField hote = new TextField("localhost");
    private final TextField port = new TextField(String.valueOf(Protocole.PORT_PAR_DEFAUT));
    private final TextField login = new TextField();
    private final PasswordField mdp = new PasswordField();
    private final Button bouton = new Button("Se connecter");
    private final Label message = new Label();

    public EcranConnexion(BiConsumer<ConnexionServeur, Session> ouvrirSession) {
        Label titre = new Label("Service des urgences");
        titre.getStyleClass().add("titre-connexion");
        Label sousTitre = new Label("Connexion au poste de travail");
        sousTitre.getStyleClass().add("sous-titre");

        GridPane grille = Gabarit.grille();
        grille.addRow(0, new Label("Serveur"), hote);
        grille.addRow(1, new Label("Port"), port);
        grille.addRow(2, new Label("Identifiant"), login);
        grille.addRow(3, new Label("Mot de passe"), mdp);

        bouton.setDefaultButton(true);
        bouton.setMaxWidth(Double.MAX_VALUE);
        bouton.getStyleClass().add("bouton-principal");
        bouton.setOnAction(e -> connecter(ouvrirSession));
        message.getStyleClass().add("message-erreur");
        message.setWrapText(true);

        VBox boite = new VBox(14, titre, sousTitre, grille, bouton, message);
        boite.getStyleClass().addAll("carte", "boite-connexion");
        boite.setMaxWidth(380);
        boite.setMaxHeight(VBox.USE_PREF_SIZE);
        racine = new StackPane(boite);
        racine.getStyleClass().add("fond-connexion");
        StackPane.setAlignment(boite, Pos.CENTER);
        Platform.runLater(login::requestFocus);
    }

    private void connecter(BiConsumer<ConnexionServeur, Session> ouvrirSession) {
        message.setText("");
        int numeroPort;
        try {
            numeroPort = Integer.parseInt(port.getText().trim());
        } catch (NumberFormatException e) {
            message.setText("Port invalide.");
            return;
        }
        bouton.setDisable(true);
        String h = hote.getText().trim();
        String l = login.getText().trim();
        String m = mdp.getText();

        // La connexion TCP bloque : elle se fait hors du thread JavaFX.
        CompletableFuture.supplyAsync(() -> {
            try {
                return new ConnexionServeur(h, numeroPort);
            } catch (Exception e) {
                throw new IllegalStateException("Serveur injoignable (" + h + ":" + numeroPort + ")");
            }
        }).thenCompose(c -> c.requete("CONNEXION", l, m)
                .whenComplete((r, e) -> { if (e != null) c.close(); })
                .thenApply(r -> new Object[]{c, r}))
          .whenComplete((res, e) -> Platform.runLater(() -> {
              bouton.setDisable(false);
              mdp.clear();
              if (e != null) {
                  message.setText(Ui.message(e));
                  return;
              }
              ConnexionServeur c = (ConnexionServeur) res[0];
              @SuppressWarnings("unchecked")
              List<String> r = (List<String>) res[1];
              ouvrirSession.accept(c, new Session(Long.parseLong(r.get(0)), r.get(1), r.get(2), r.get(3)));
          }));
    }

    @Override
    public Parent racine() {
        return racine;
    }
}
