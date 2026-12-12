package com.urgences.client;

import com.urgences.modele.Role;
import javafx.collections.FXCollections;
import javafx.scene.Parent;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.Spinner;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.LocalDate;
import java.util.Locale;

import static com.urgences.client.Ui.colonne;

/** Poste de l'administrateur : comptes, journal, statistiques. */
public class EcranAdministrateur implements Ecran {

    private final ConnexionServeur serveur;
    private final Label barreEtat = new Label();
    private final Parent racine;

    public EcranAdministrateur(ConnexionServeur serveur, Session session, Runnable deconnexion) {
        this.serveur = serveur;
        TabPane onglets = new TabPane(
                new Tab("Statistiques", ongletStatistiques()),
                new Tab("Comptes", ongletComptes()),
                new Tab("Journal", ongletJournal()));
        onglets.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        racine = Gabarit.page("Administration", session, deconnexion, onglets, barreEtat);
        Ui.info(barreEtat, "Connecté");
    }

    // --- Comptes ---------------------------------------------------------

    private Parent ongletComptes() {
        TextField login = new TextField();
        PasswordField mdp = new PasswordField();
        ComboBox<Role> role = new ComboBox<>(FXCollections.observableArrayList(Role.values()));
        role.setValue(Role.INFIRMIER);
        TextField nom = new TextField();
        TextField prenom = new TextField();
        GridPane g = Gabarit.grille();
        g.addRow(0, new Label("Identifiant"), login);
        g.addRow(1, new Label("Mot de passe"), mdp);
        g.addRow(2, new Label("Rôle"), role);
        g.addRow(3, new Label("Nom"), nom);
        g.addRow(4, new Label("Prénom"), prenom);
        Label aide = new Label("Identifiant : 3 à 30 caractères. Mot de passe : 8 caractères minimum.");
        aide.getStyleClass().add("aide");
        Button creer = new Button("Créer le compte");
        creer.getStyleClass().add("bouton-principal");
        creer.setOnAction(e -> Ui.executer(serveur.requete("CREER_UTILISATEUR", login.getText().trim(),
                mdp.getText(), role.getValue(), nom.getText().trim(), prenom.getText().trim()), r -> {
            Ui.info(barreEtat, "Compte « " + login.getText().trim() + " » créé (" + role.getValue().name().toLowerCase() + ").");
            login.clear();
            mdp.clear();
            nom.clear();
            prenom.clear();
        }, barreEtat));
        VBox carte = Gabarit.carte("Nouveau compte", g, aide, creer);
        carte.setMaxWidth(420);
        return new VBox(carte);
    }

    // --- Journal ---------------------------------------------------------

    private Parent ongletJournal() {
        TableView<Lignes.Journal> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.getColumns().add(colonne("Date", Lignes.Journal::date, 150));
        table.getColumns().add(colonne("Utilisateur", Lignes.Journal::utilisateurId, 80));
        table.getColumns().add(colonne("Action", Lignes.Journal::action, 170));
        table.getColumns().add(colonne("Détails", Lignes.Journal::details, 400));
        Spinner<Integer> nombre = new Spinner<>(10, 500, 100, 10);
        Button actualiser = new Button("Actualiser");
        Runnable charger = () -> Ui.executer(serveur.liste("JOURNAL", nombre.getValue()), lignes ->
                table.setItems(FXCollections.observableArrayList(lignes.stream().map(Lignes.Journal::depuis).toList())),
                barreEtat);
        actualiser.setOnAction(e -> charger.run());
        charger.run();
        HBox barre = new HBox(8, new Label("Dernières entrées :"), nombre, actualiser);
        VBox.setVgrow(table, Priority.ALWAYS);
        VBox carte = Gabarit.carte("Journal des actions", barre, table);
        VBox.setVgrow(carte, Priority.ALWAYS);
        return new VBox(carte);
    }

    // --- Statistiques ----------------------------------------------------

    private Parent ongletStatistiques() {
        DatePicker jour = new DatePicker(LocalDate.now());
        Button actualiser = new Button("Actualiser");

        TableView<Lignes.Stat> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        TableColumn<Lignes.Stat, Integer> niveau = colonne("Niveau", Lignes.Stat::niveau, 110);
        niveau.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(Integer n, boolean vide) {
                super.updateItem(n, vide);
                getStyleClass().removeIf(s -> s.startsWith("niveau-"));
                setText(vide || n == null ? null : Ui.libelleNiveau(n));
                if (!vide && n != null) {
                    getStyleClass().add(Ui.classeNiveau(n));
                }
            }
        });
        table.getColumns().add(niveau);
        table.getColumns().add(colonne("Pris en charge", Lignes.Stat::nombre, 110));
        table.getColumns().add(colonne("Attente moyenne", s -> s.nombre() == 0 ? "—" : s.attenteMinutes() + " min", 120));
        table.getColumns().add(colonne("Dans les délais", s -> s.nombre() == 0 ? "—"
                : String.format(Locale.FRANCE, "%.0f %%", s.taux() * 100), 120));
        table.setPrefHeight(190);

        NumberAxis axe = new NumberAxis();
        axe.setMinorTickVisible(false);
        axe.setTickLabelFormatter(new javafx.util.StringConverter<>() {
            @Override public String toString(Number n)   { return n.doubleValue() % 1 == 0 ? String.valueOf(n.intValue()) : ""; }
            @Override public Number fromString(String s) { return Integer.valueOf(s); }
        });
        BarChart<String, Number> graphe = new BarChart<>(new CategoryAxis(), axe);
        graphe.setTitle("Patients pris en charge par niveau");
        graphe.setLegendVisible(false);
        graphe.setAnimated(false);
        graphe.setPrefHeight(260);

        PanneauBoxes boxes = new PanneauBoxes(serveur, barreEtat);

        Runnable charger = () -> {
            boxes.actualiser();
            Ui.executer(serveur.liste("STATS", jour.getValue()), lignes -> {
                var stats = lignes.stream().map(Lignes.Stat::depuis).toList();
                table.setItems(FXCollections.observableArrayList(stats));
                XYChart.Series<String, Number> serie = new XYChart.Series<>();
                for (Lignes.Stat s : stats) {
                    serie.getData().add(new XYChart.Data<>(Ui.libelleNiveau(s.niveau()), s.nombre()));
                }
                graphe.getData().clear();
                graphe.getData().add(serie);
                for (int i = 0; i < serie.getData().size(); i++) {
                    serie.getData().get(i).getNode().getStyleClass().add("barre-" + Ui.classeNiveau(i + 1));
                }
            }, barreEtat);
        };
        actualiser.setOnAction(e -> charger.run());
        charger.run();

        HBox barre = new HBox(8, new Label("Journée du"), jour, actualiser);
        VBox gauche = Gabarit.carte("Indicateurs par niveau de tri", barre, table, graphe);
        HBox.setHgrow(gauche, Priority.ALWAYS);
        VBox droite = Gabarit.carte("Boxes", boxes);
        droite.setPrefWidth(320);
        return new HBox(14, gauche, droite);
    }

    @Override
    public Parent racine() {
        return racine;
    }
}
