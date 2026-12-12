package com.urgences.serveur;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.service.ServiceAuthentification;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static com.urgences.Fabrique.nouvelleBase;
import static org.junit.jupiter.api.Assertions.*;

class DonneesDemonstrationTest {

    @TempDir
    Path dossier;

    private int compter(BaseDeDonnees bdd, String sql) throws Exception {
        return bdd.lire(c -> {
            try (var st = c.createStatement(); var rs = st.executeQuery(sql)) {
                return rs.getInt(1);
            }
        });
    }

    @Test
    void uneBaseNeuveEstRempliePuisJamaisEcrasee() throws Exception {
        BaseDeDonnees bdd = nouvelleBase(dossier);
        ServiceAuthentification auth = new ServiceAuthentification(bdd, 1_000);
        auth.creerAdminSiAbsent("Admin2026".toCharArray());

        assertTrue(DonneesDemonstration.remplirSiVide(bdd, auth, "Admin2026".toCharArray()));
        assertEquals(10, compter(bdd, "SELECT COUNT(*) FROM utilisateur"));
        assertEquals(2, compter(bdd, "SELECT COUNT(*) FROM utilisateur WHERE role = 'AGENT_ACCUEIL'"));
        assertEquals(3, compter(bdd, "SELECT COUNT(*) FROM utilisateur WHERE role = 'INFIRMIER'"));
        assertEquals(4, compter(bdd, "SELECT COUNT(*) FROM utilisateur WHERE role = 'MEDECIN'"));
        assertEquals(14, compter(bdd, "SELECT COUNT(*) FROM patient"));
        assertEquals(2, compter(bdd, "SELECT COUNT(*) FROM passage WHERE statut = 'ATTENTE_TRI'"));
        assertEquals(6, compter(bdd, "SELECT COUNT(*) FROM passage WHERE statut = 'EN_ATTENTE'"));
        assertEquals(2, compter(bdd, "SELECT COUNT(*) FROM passage WHERE statut = 'EN_SOINS'"));
        assertEquals(5, compter(bdd, "SELECT COUNT(*) FROM passage WHERE statut = 'TERMINE'"));
        assertEquals("doc3", bdd.lire(c -> {
            try (var st = c.createStatement(); var rs = st.executeQuery(
                    "SELECT u.login FROM medecin_filiere m JOIN utilisateur u ON u.id = m.utilisateur_id"
                            + " WHERE m.filiere = 'PEDIATRIE'")) {
                return rs.getString(1);
            }
        }));
        assertEquals("doc", auth.connecter("doc", "Medecin123".toCharArray()).getLogin());

        assertFalse(DonneesDemonstration.remplirSiVide(bdd, auth, "Admin2026".toCharArray()),
                "une base déjà utilisée n'est jamais écrasée");
        assertEquals(14, compter(bdd, "SELECT COUNT(*) FROM patient"));
    }
}
