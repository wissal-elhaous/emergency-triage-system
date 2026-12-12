package com.urgences.client;

import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;

/** Une tuile par box : vert si libre, gris si occupé. */
public final class PanneauBoxes extends FlowPane {

    private final ConnexionServeur serveur;
    private final Label barreEtat;

    public PanneauBoxes(ConnexionServeur serveur, Label barreEtat) {
        super(10, 10);
        this.serveur = serveur;
        this.barreEtat = barreEtat;
        setPadding(new Insets(4, 0, 4, 0));
    }

    public void actualiser() {
        Ui.executer(serveur.liste("BOXES"), lignes -> {
            getChildren().clear();
            for (var l : lignes) {
                Lignes.BoxEtat b = Lignes.BoxEtat.depuis(l);
                Label nom = new Label(b.filiere().isEmpty() ? b.nom()
                        : b.nom() + " · " + Lignes.libelleFiliere(b.filiere()));
                nom.getStyleClass().add("box-nom");
                Label etat = new Label(b.libre() ? "Libre" : "Passage " + b.passageId());
                VBox tuile = new VBox(2, nom, etat);
                tuile.getStyleClass().addAll("box", b.libre() ? "box-libre" : "box-occupe");
                getChildren().add(tuile);
            }
        }, barreEtat);
    }
}
