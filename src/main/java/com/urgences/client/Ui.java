package com.urgences.client;

import com.urgences.modele.NiveauTri;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.scene.control.Alert;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Function;

/** Petits outils partagés par les écrans. */
public final class Ui {

    public static final DateTimeFormatter HEURE = DateTimeFormatter.ofPattern("HH:mm");

    private Ui() { }

    /**
     * Attend la réponse du serveur SANS bloquer l'interface, puis exécute la suite
     * dans le thread JavaFX (seul thread autorisé à modifier l'écran).
     */
    public static <T> void executer(CompletableFuture<T> appel, Consumer<T> succes, Label barreEtat) {
        appel.whenComplete((valeur, erreur) -> Platform.runLater(() -> {
            if (erreur == null) {
                succes.accept(valeur);
            } else if (barreEtat != null) {
                erreur(barreEtat, message(erreur));
            } else {
                alerte(message(erreur));
            }
        }));
    }

    /** Message lisible pour une erreur réseau ou serveur. */
    public static String message(Throwable e) {
        Throwable cause = e instanceof CompletionException && e.getCause() != null ? e.getCause() : e;
        if (cause instanceof TimeoutException) {
            return "Le serveur ne répond pas.";
        }
        return cause.getMessage() == null ? cause.toString() : cause.getMessage();
    }

    public static void info(Label barre, String texte) {
        barre.setText(HEURE.format(LocalDateTime.now()) + "  " + texte);
        barre.getStyleClass().setAll("barre-etat");
    }

    public static void erreur(Label barre, String texte) {
        barre.setText(HEURE.format(LocalDateTime.now()) + "  " + texte);
        barre.getStyleClass().setAll("barre-etat", "barre-erreur");
    }

    public static void alerte(String texte) {
        Alert a = new Alert(Alert.AlertType.ERROR, texte);
        a.setHeaderText(null);
        a.showAndWait();
    }

    /** Colonne de tableau dont la valeur est calculée par une fonction. */
    public static <L, V> TableColumn<L, V> colonne(String titre, Function<L, V> valeur, double largeur) {
        TableColumn<L, V> c = new TableColumn<>(titre);
        c.setCellValueFactory(d -> new ReadOnlyObjectWrapper<>(valeur.apply(d.getValue())));
        c.setPrefWidth(largeur);
        return c;
    }

    /** Classe CSS d'un niveau de tri : niveau-1 (rouge) à niveau-5 (bleu). */
    public static String classeNiveau(int niveau) {
        return "niveau-" + niveau;
    }

    public static String libelleNiveau(int niveau) {
        NiveauTri n = NiveauTri.depuisNiveau(niveau);
        return n.getNiveau() + " · " + n.getCouleur();
    }

    public static String heure(LocalDateTime d) {
        return d == null ? "" : HEURE.format(d);
    }

    /** Liste déroulante des filières, affichées par leur nom (« Traumatologie » et non TRAUMATOLOGIE). */
    public static javafx.scene.control.ComboBox<com.urgences.modele.Filiere> choixFiliere() {
        var choix = new javafx.scene.control.ComboBox<>(
                javafx.collections.FXCollections.observableArrayList(com.urgences.modele.Filiere.values()));
        choix.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(com.urgences.modele.Filiere f) {
                return f == null ? "" : f.getLibelle();
            }

            @Override
            public com.urgences.modele.Filiere fromString(String s) {
                return null;
            }
        });
        choix.setValue(com.urgences.modele.Filiere.MEDECINE);
        return choix;
    }
}
