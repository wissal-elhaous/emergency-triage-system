package com.urgences.client;

import com.urgences.modele.Ccmu;
import com.urgences.modele.Orientation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import javafx.util.StringConverter;

import java.util.function.Consumer;

import static com.urgences.client.Ui.colonne;

/** Poste du médecin : file d'attente, appel du patient suivant, clôture des passages. */
public class EcranMedecin implements Ecran {

    private final ConnexionServeur serveur;
    private final Label barreEtat = new Label();
    private final Parent racine;
    private final TableauFile file;
    private final PanneauBoxes boxes;
    private final TableView<Lignes.EnSoins> mesPatients = new TableView<>();
    private final Timeline minuterie;
    private final Label filieres = new Label();
    private final Consumer<ConnexionServeur.Notification> ecouteur;

    public EcranMedecin(ConnexionServeur serveur, Session session, Runnable deconnexion) {
        this.serveur = serveur;
        this.file = new TableauFile(serveur, barreEtat);
        this.boxes = new PanneauBoxes(serveur, barreEtat);

        Button appeler = new Button("Appeler le patient suivant");
        appeler.getStyleClass().addAll("bouton-principal", "bouton-appel");
        appeler.setOnAction(e -> appelerSuivant());
        VBox.setVgrow(file, Priority.ALWAYS);
        filieres.getStyleClass().add("aide");
        VBox carteFile = Gabarit.carte("File d'attente (ordre de passage)", filieres, file, appeler);
        HBox.setHgrow(carteFile, Priority.ALWAYS);

        mesPatients.setPlaceholder(new Label("Aucun patient en soins"));
        mesPatients.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        mesPatients.getColumns().add(colonne("Patient", Lignes.EnSoins::patient, 140));
        mesPatients.getColumns().add(colonne("Niveau", p -> Ui.libelleNiveau(p.niveau()), 80));
        mesPatients.getColumns().add(colonne("Depuis", p -> Ui.heure(p.depuis()), 60));
        mesPatients.getColumns().add(colonne("Filière", p -> Lignes.libelleFiliere(p.filiere()), 95));
        mesPatients.getColumns().add(colonne("Motif", Lignes.EnSoins::motif, 130));
        Button cloturer = new Button("Clôturer le passage…");
        cloturer.setOnAction(e -> cloturer());
        VBox.setVgrow(mesPatients, Priority.ALWAYS);
        VBox carteSoins = Gabarit.carte("Mes patients en soins", mesPatients, cloturer);
        carteSoins.setPrefWidth(400);
        carteSoins.setMinWidth(340);

        HBox haut = new HBox(14, carteFile, carteSoins);
        VBox.setVgrow(haut, Priority.ALWAYS);
        VBox contenu = new VBox(14, haut, Gabarit.carte("Boxes", boxes));
        racine = Gabarit.page("Prise en charge médicale", session, deconnexion, contenu, barreEtat);

        ecouteur = n -> Platform.runLater(this::actualiser);
        serveur.ajouterEcouteur(ecouteur);
        minuterie = new Timeline(new KeyFrame(Duration.minutes(1), e -> file.refresh()));
        minuterie.setCycleCount(Timeline.INDEFINITE);
        minuterie.play();
        actualiser();
        Ui.info(barreEtat, "Connecté");
    }

    private void actualiser() {
        file.actualiser();
        boxes.actualiser();
        Ui.executer(serveur.liste("MES_FILIERES"), lignes -> filieres.setText(lignes.isEmpty()
                ? "Médecin polyvalent : vous recevez le plus urgent de tout le service."
                : "Vos filières : " + String.join(", ", lignes.stream().map(l -> Lignes.libelleFiliere(l.get(0))).toList())
                + ". Vous recevez d'abord les urgences vitales, puis vos filières, sinon vous venez en renfort."),
                barreEtat);
        Ui.executer(serveur.liste("MES_PATIENTS"), lignes -> mesPatients.setItems(
                FXCollections.observableArrayList(lignes.stream().map(Lignes.EnSoins::depuis).toList())), barreEtat);
    }

    private void appelerSuivant() {
        Ui.executer(serveur.requete("APPELER_SUIVANT"), r -> {
            String texte = r.get(2) + " " + r.get(3) + " → " + r.get(1);
            Ui.info(barreEtat, "Patient appelé : " + texte);
            Alert a = new Alert(Alert.AlertType.INFORMATION,
                    "Motif : " + r.get(4) + "\nNiveau : " + Ui.libelleNiveau(Integer.parseInt(r.get(5))));
            a.setTitle("Patient suivant");
            a.setHeaderText(texte);
            a.show();
        }, barreEtat);
    }

    private void cloturer() {
        Lignes.EnSoins p = mesPatients.getSelectionModel().getSelectedItem();
        if (p == null) {
            Ui.erreur(barreEtat, "Sélectionnez un de vos patients.");
            return;
        }
        ComboBox<Ccmu> ccmu = new ComboBox<>(FXCollections.observableArrayList(Ccmu.values()));
        ccmu.setConverter(new StringConverter<>() {
            @Override public String toString(Ccmu c)   { return c == null ? "" : c.getCode() + " — " + c.getDescription(); }
            @Override public Ccmu fromString(String s) { return null; }
        });
        ComboBox<Orientation> orientation = new ComboBox<>(FXCollections.observableArrayList(Orientation.values()));
        GridPane g = Gabarit.grille();
        g.addRow(0, new Label("CCMU"), ccmu);
        g.addRow(1, new Label("Orientation"), orientation);

        Dialog<ButtonType> dialogue = new Dialog<>();
        dialogue.setTitle("Clôturer le passage");
        dialogue.setHeaderText(p.patient() + " — " + p.motif());
        dialogue.getDialogPane().setContent(g);
        dialogue.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialogue.getDialogPane().lookupButton(ButtonType.OK).disableProperty()
                .bind(ccmu.valueProperty().isNull().or(orientation.valueProperty().isNull()));
        dialogue.showAndWait().filter(b -> b == ButtonType.OK).ifPresent(b ->
                Ui.executer(serveur.requete("CLOTURER", p.id(), ccmu.getValue().getCode(), orientation.getValue()),
                        r -> Ui.info(barreEtat, "Passage de " + p.patient() + " clôturé, box libéré."), barreEtat));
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
