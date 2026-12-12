package com.urgences.client;

import com.urgences.modele.Filiere;
import com.urgences.modele.NiveauTri;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.function.Consumer;

import static com.urgences.client.Ui.colonne;

/**
 * Poste de l'infirmier organisateur de l'accueil : enregistrer les arrivées,
 * trier, re-trier, surveiller la file.
 */
public class EcranInfirmier implements Ecran {

    private final ConnexionServeur serveur;
    private final Label barreEtat = new Label();
    private final ComboBox<Filiere> choixFiliere = Ui.choixFiliere();
    private final Parent racine;
    private final TableView<Lignes.ATrier> aTrier = new TableView<>();
    private final TableauFile file;
    private final Timeline minuterie;
    private final Consumer<ConnexionServeur.Notification> ecouteur;

    private final TextField nom = new TextField();
    private final TextField prenom = new TextField();
    private final DatePicker naissance = new DatePicker();
    private final ChoiceBox<String> sexe = new ChoiceBox<>(FXCollections.observableArrayList("", "F", "M", "X"));
    private final TextArea motif = new TextArea();

    public EcranInfirmier(ConnexionServeur serveur, Session session, Runnable deconnexion) {
        this.serveur = serveur;
        this.file = new TableauFile(serveur, barreEtat);

        // --- Nouvelle arrivée ---
        motif.setPrefRowCount(3);
        motif.setWrapText(true);
        sexe.setValue("");
        naissance.setPromptText("jj/mm/aaaa");
        GridPane formulaire = Gabarit.grille();
        formulaire.addRow(0, new Label("Nom"), nom);
        formulaire.addRow(1, new Label("Prénom"), prenom);
        formulaire.addRow(2, new Label("Naissance"), naissance);
        formulaire.addRow(3, new Label("Sexe"), sexe);
        formulaire.addRow(4, new Label("Motif"), motif);
        Button enregistrer = new Button("Enregistrer l'arrivée");
        enregistrer.getStyleClass().add("bouton-principal");
        enregistrer.setMaxWidth(Double.MAX_VALUE);
        enregistrer.setOnAction(e -> enregistrerArrivee());
        VBox carteArrivee = Gabarit.carte("Nouvelle arrivée", formulaire, enregistrer);
        carteArrivee.setPrefWidth(330);
        carteArrivee.setMinWidth(300);

        // --- Patients à trier ---
        aTrier.setPlaceholder(new Label("Aucun patient en attente de tri"));
        aTrier.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        aTrier.getColumns().add(colonne("Patient", Lignes.ATrier::patient, 160));
        aTrier.getColumns().add(colonne("Arrivée", a -> Ui.heure(a.arrivee()), 70));
        aTrier.getColumns().add(colonne("Motif", Lignes.ATrier::motif, 260));
        aTrier.setPrefHeight(170);
        HBox boutonsTri = new HBox(8);
        boutonsTri.setAlignment(Pos.CENTER_LEFT);
        choixFiliere.setValue(Filiere.MEDECINE);
        boutonsTri.getChildren().addAll(new Label("Filière :"), choixFiliere, new Label("Trier :"));
        for (NiveauTri n : NiveauTri.values()) {
            Button b = new Button(n.getNiveau() + " · " + n.getCouleur());
            b.getStyleClass().addAll("bouton-niveau", Ui.classeNiveau(n.getNiveau()));
            b.setTooltip(new javafx.scene.control.Tooltip(n.getLibelle() + " — délai " + n.getDelaiMax().toMinutes() + " min"));
            b.setOnAction(e -> trier(n));
            boutonsTri.getChildren().add(b);
        }
        VBox carteTri = Gabarit.carte("À trier", aTrier, boutonsTri);

        // --- File d'attente ---
        Button retrier = new Button("Re-trier le patient sélectionné…");
        retrier.setOnAction(e -> retrier());
        VBox.setVgrow(file, Priority.ALWAYS);
        VBox carteFile = Gabarit.carte("File d'attente (ordre de passage)", file, retrier);
        VBox.setVgrow(carteFile, Priority.ALWAYS);

        VBox droite = new VBox(14, carteTri, carteFile);
        HBox.setHgrow(droite, Priority.ALWAYS);
        HBox contenu = new HBox(14, carteArrivee, droite);
        racine = Gabarit.page("Accueil et triage", session, deconnexion, contenu, barreEtat);

        // Mise à jour automatique : à chaque notification, et chaque minute pour les temps d'attente.
        ecouteur = n -> Platform.runLater(this::actualiser);
        serveur.ajouterEcouteur(ecouteur);
        minuterie = new Timeline(new KeyFrame(Duration.minutes(1), e -> file.refresh()));
        minuterie.setCycleCount(Timeline.INDEFINITE);
        minuterie.play();
        actualiser();
        Ui.info(barreEtat, "Connecté");
    }

    private void actualiser() {
        Ui.executer(serveur.liste("A_TRIER"), lignes -> {
            Lignes.ATrier choisi = aTrier.getSelectionModel().getSelectedItem();
            aTrier.setItems(FXCollections.observableArrayList(lignes.stream().map(Lignes.ATrier::depuis).toList()));
            if (choisi != null) {
                aTrier.getItems().stream().filter(a -> a.id() == choisi.id()).findFirst()
                        .ifPresent(a -> aTrier.getSelectionModel().select(a));
            }
            if (aTrier.getSelectionModel().isEmpty() && !aTrier.getItems().isEmpty()) {
                aTrier.getSelectionModel().selectFirst();
            }
        }, barreEtat);
        file.actualiser();
    }

    private void enregistrerArrivee() {
        if (nom.getText().isBlank() || prenom.getText().isBlank() || motif.getText().isBlank()) {
            Ui.erreur(barreEtat, "Nom, prénom et motif sont obligatoires.");
            return;
        }
        String date = naissance.getValue() == null ? "" : naissance.getValue().toString();
        Ui.executer(serveur.requete("ARRIVEE", nom.getText().trim(), prenom.getText().trim(), date,
                sexe.getValue(), motif.getText().trim()), r -> {
            Ui.info(barreEtat, "Arrivée enregistrée : " + nom.getText().trim().toUpperCase()
                    + " " + prenom.getText().trim() + " (passage " + r.get(0) + "). À trier.");
            nom.clear();
            prenom.clear();
            naissance.setValue(null);
            sexe.setValue("");
            motif.clear();
            nom.requestFocus();
        }, barreEtat);
    }

    private void trier(NiveauTri niveau) {
        Lignes.ATrier p = aTrier.getSelectionModel().getSelectedItem();
        if (p == null) {
            Ui.erreur(barreEtat, "Sélectionnez d'abord un patient à trier.");
            return;
        }
        Filiere filiere = choixFiliere.getValue() == null ? Filiere.MEDECINE : choixFiliere.getValue();
        // 13 arguments : passage, niveau, 9 constantes (vides), commentaire, filière
        Ui.executer(serveur.requete("TRIER", p.id(), niveau.getNiveau(), "", "", "", "", "", "", "", "", "", "",
                        filiere.name()),
                r -> Ui.info(barreEtat, p.patient() + " trié(e) " + niveau.getCouleur().toLowerCase()
                        + " (délai " + niveau.getDelaiMax().toMinutes() + " min), filière "
                        + filiere.getLibelle().toLowerCase() + "."), barreEtat);
    }

    private void retrier() {
        Lignes.Attente p = file.getSelectionModel().getSelectedItem();
        if (p == null) {
            Ui.erreur(barreEtat, "Sélectionnez un patient dans la file.");
            return;
        }
        Dialog<ButtonType> dialogue = new Dialog<>();
        dialogue.setTitle("Re-trier");
        dialogue.setHeaderText(p.patient() + " — actuellement " + Ui.libelleNiveau(p.niveau()));
        ComboBox<NiveauTri> niveau = new ComboBox<>(FXCollections.observableArrayList(NiveauTri.values()));
        niveau.setValue(NiveauTri.depuisNiveau(p.niveau()));
        TextField commentaire = new TextField();
        commentaire.setPromptText("ex. douleur thoracique apparue en salle d'attente");
        commentaire.setPrefColumnCount(30);
        ComboBox<Filiere> filiere = Ui.choixFiliere();
        filiere.setValue(p.filiere().isEmpty() ? Filiere.MEDECINE : Filiere.valueOf(p.filiere()));
        GridPane g = Gabarit.grille();
        g.addRow(0, new Label("Nouveau niveau"), niveau);
        g.addRow(1, new Label("Filière"), filiere);
        g.addRow(2, new Label("Motif du re-tri"), commentaire);
        dialogue.getDialogPane().setContent(g);
        dialogue.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialogue.showAndWait().filter(b -> b == ButtonType.OK).ifPresent(b ->
                Ui.executer(serveur.requete("RETRIER", p.id(), niveau.getValue().getNiveau(),
                                "", "", "", "", "", "", "", "", "", commentaire.getText(), filiere.getValue().name()),
                        r -> Ui.info(barreEtat, p.patient() + " re-trié(e) " + niveau.getValue().getCouleur().toLowerCase() + "."),
                        barreEtat));
    }

    @Override
    public Parent racine() {
        return racine;
    }

    @Override
    public void fermer() {
        minuterie.stop();
        serveur.retirerEcouteur(ecouteur);
    }
}
