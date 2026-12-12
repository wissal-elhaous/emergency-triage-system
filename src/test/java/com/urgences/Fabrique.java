package com.urgences;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.modele.Infirmier;
import com.urgences.modele.Medecin;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Passage;
import com.urgences.modele.Patient;

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDateTime;

/** Objets de test prêts à l'emploi. */
public final class Fabrique {

    /** Heure de référence de tous les tests. */
    public static final LocalDateTime T0 = LocalDateTime.of(2026, 11, 15, 8, 0);

    private Fabrique() { }

    /** Base SQLite neuve, dans un dossier temporaire, avec le schéma créé. */
    public static BaseDeDonnees nouvelleBase(Path dossier) throws SQLException {
        BaseDeDonnees bdd = new BaseDeDonnees(dossier.resolve("test.db").toString());
        bdd.initialiserSchema();
        return bdd;
    }

    public static Infirmier ioa() {
        return new Infirmier(10, "ioa", "h", "s", "MARTIN", "Sophie", true);
    }

    public static Medecin medecin() {
        return new Medecin(20, "doc", "h", "s", "BENALI", "Karim", true);
    }

    public static Patient patient(String nom) {
        return new Patient(0, nom, "Test", null, null, null);
    }

    /** Passage arrivé {@code minutes} après T0, non trié. */
    public static Passage passage(long id, int minutes) {
        return new Passage(id, patient("P" + id), "motif", T0.plusMinutes(minutes));
    }

    /** Passage arrivé {@code minutes} après T0 et trié au niveau donné. */
    public static Passage passage(long id, int minutes, NiveauTri niveau) {
        Passage p = passage(id, minutes);
        p.trier(niveau, ioa());
        return p;
    }
}
