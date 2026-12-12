package com.urgences.client;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Mise en page commune : bandeau en haut, contenu au centre, barre d'état en bas. */
public final class Gabarit {

    private Gabarit() { }

    public static BorderPane page(String titre, Session session, Runnable deconnexion, Node contenu, Label barreEtat) {
        Label nomApp = new Label("Urgences");
        nomApp.getStyleClass().add("titre-app");
        Label nomEcran = new Label(titre);
        nomEcran.getStyleClass().add("titre-ecran");
        Region espace = new Region();
        HBox.setHgrow(espace, Priority.ALWAYS);
        Label qui = new Label(session.nomComplet() + " · " + session.role().toLowerCase());
        qui.getStyleClass().add("utilisateur");
        Button sortir = new Button("Déconnexion");
        sortir.setOnAction(e -> deconnexion.run());
        HBox bandeau = new HBox(14, nomApp, nomEcran, espace, qui, sortir);
        bandeau.setAlignment(Pos.CENTER_LEFT);
        bandeau.getStyleClass().add("bandeau");

        barreEtat.getStyleClass().setAll("barre-etat");
        barreEtat.setMaxWidth(Double.MAX_VALUE);

        BorderPane page = new BorderPane(contenu, bandeau, null, barreEtat, null);
        BorderPane.setMargin(contenu, new Insets(14));
        return page;
    }

    /** Formulaire en deux colonnes : libellés à gauche (jamais tronqués), champs à droite. */
    public static GridPane grille() {
        GridPane g = new GridPane();
        g.setHgap(10);
        g.setVgap(8);
        ColumnConstraints libelles = new ColumnConstraints();
        libelles.setMinWidth(Region.USE_PREF_SIZE);
        ColumnConstraints champs = new ColumnConstraints();
        champs.setHgrow(Priority.ALWAYS);
        champs.setFillWidth(true);
        g.getColumnConstraints().addAll(libelles, champs);
        return g;
    }

    /** Bloc titré (« carte »). */
    public static VBox carte(String titre, Node... contenu) {
        Label t = new Label(titre);
        t.getStyleClass().add("titre-carte");
        VBox v = new VBox(10, t);
        v.getChildren().addAll(contenu);
        v.getStyleClass().add("carte");
        return v;
    }
}
