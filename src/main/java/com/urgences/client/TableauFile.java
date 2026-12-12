package com.urgences.client;

import javafx.collections.FXCollections;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;

import java.time.LocalDateTime;
import java.util.List;

import static com.urgences.client.Ui.colonne;

/**
 * Tableau de la file d'attente, dans l'ordre de passage, coloré selon le niveau de tri.
 * Les patients dont l'échéance est dépassée sont signalés.
 */
public final class TableauFile extends TableView<Lignes.Attente> {

    private final ConnexionServeur serveur;
    private final Label barreEtat;

    public TableauFile(ConnexionServeur serveur, Label barreEtat) {
        this.serveur = serveur;
        this.barreEtat = barreEtat;
        setPlaceholder(new Label("Aucun patient en attente"));

        TableColumn<Lignes.Attente, Number> rang = new TableColumn<>("#");
        rang.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(Number item, boolean vide) {
                super.updateItem(item, vide);
                setText(vide || getTableRow() == null ? null : String.valueOf(getIndex() + 1));
            }
        });
        rang.setMinWidth(34);
        rang.setPrefWidth(34);
        rang.setMaxWidth(40);
        rang.setSortable(false);

        TableColumn<Lignes.Attente, Integer> niveau = colonne("Niveau", Lignes.Attente::niveau, 92);
        niveau.setMinWidth(92);
        niveau.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(Integer n, boolean vide) {
                super.updateItem(n, vide);
                getStyleClass().removeIf(s -> s.startsWith("niveau-"));
                if (vide || n == null) {
                    setText(null);
                } else {
                    setText(Ui.libelleNiveau(n));
                    getStyleClass().add(Ui.classeNiveau(n));
                }
            }
        });

        TableColumn<Lignes.Attente, String> echeance = colonne("Échéance", this::texteEcheance, 140);
        echeance.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(String texte, boolean vide) {
                super.updateItem(texte, vide);
                setText(vide ? null : texte);
                getStyleClass().remove("retard");
                if (!vide && texte != null && texte.startsWith("retard")) {
                    getStyleClass().add("retard");
                }
            }
        });

        echeance.setMinWidth(125);

        getColumns().add(rang);
        getColumns().add(niveau);
        getColumns().add(colonne("Patient", Lignes.Attente::patient, 160));
        getColumns().add(colonne("Filière", Lignes.Attente::libelleFiliere, 105));
        TableColumn<Lignes.Attente, String> motif = colonne("Motif", Lignes.Attente::motif, 200);
        getColumns().add(motif);
        TableColumn<Lignes.Attente, String> arrivee = colonne("Arrivée", a -> Ui.heure(a.arrivee()), 60);
        arrivee.setMinWidth(55);
        TableColumn<Lignes.Attente, String> attente =
                colonne("Attente", a -> a.attenteMinutes(LocalDateTime.now()) + " min", 65);
        attente.setMinWidth(62);
        getColumns().add(arrivee);
        getColumns().add(attente);
        getColumns().add(echeance);
        for (TableColumn<Lignes.Attente, ?> c : getColumns()) {
            c.setSortable(false);              // l'ordre affiché EST l'ordre de passage
        }
        // Le motif prend toute la largeur restante.
        motif.prefWidthProperty().bind(widthProperty()
                .subtract(rang.widthProperty()).subtract(niveau.widthProperty())
                .subtract(getColumns().get(2).widthProperty()).subtract(arrivee.widthProperty())
                .subtract(attente.widthProperty()).subtract(echeance.widthProperty()).subtract(20));

        setRowFactory(t -> new TableRow<>() {
            @Override
            protected void updateItem(Lignes.Attente a, boolean vide) {
                super.updateItem(a, vide);
                getStyleClass().removeIf(s -> s.startsWith("ligne-"));
                if (!vide && a != null) {
                    getStyleClass().add("ligne-niveau-" + a.niveau());
                }
            }
        });
    }

    private String texteEcheance(Lignes.Attente a) {
        long marge = a.margeMinutes(LocalDateTime.now());
        if (a.niveau() == 1) {
            return "immédiat";
        }
        return marge >= 0 ? "dans " + marge + " min · " + Ui.heure(a.echeance())
                          : "retard " + (-marge) + " min";
    }

    /** Recharge la file depuis le serveur. */
    public void actualiser() {
        Ui.executer(serveur.liste("FILE"), lignes -> {
            Lignes.Attente choisi = getSelectionModel().getSelectedItem();
            List<Lignes.Attente> file = lignes.stream().map(Lignes.Attente::depuis).toList();
            setItems(FXCollections.observableArrayList(file));
            if (choisi != null) {
                file.stream().filter(a -> a.id() == choisi.id()).findFirst()
                        .ifPresent(a -> getSelectionModel().select(a));
            }
        }, barreEtat);
    }
}
