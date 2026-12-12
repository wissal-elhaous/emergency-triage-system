package com.urgences.serveur;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LanceurTest {

    @TempDir
    Path maison;

    private final String ancienneMaison = System.getProperty("user.home");

    @AfterEach
    void remettre() {
        System.setProperty("user.home", ancienneMaison);
        System.clearProperty("URGENCES_ADMIN_MDP");
        System.clearProperty("URGENCES_DONNEES_DEMO");
    }

    @Test
    void premierLancementDemandeLaBaseDeDemonstration() throws Exception {
        System.setProperty("user.home", maison.toString());
        Path base = Lanceur.preparerDonnees();
        assertEquals(maison.resolve("Urgences-donnees").resolve("urgences.db"), base);
        assertEquals("1", ServeurMain.parametre("URGENCES_DONNEES_DEMO"));
        assertTrue(Files.exists(base.resolveSibling("base-demo.txt")));
    }

    @Test
    void uneBaseDUneVersionPrecedenteEstMiseDeCote() throws Exception {
        System.setProperty("user.home", maison.toString());
        Path dossier = Files.createDirectories(maison.resolve("Urgences-donnees"));
        Files.writeString(dossier.resolve("urgences.db"), "ancienne");
        Lanceur.preparerDonnees();
        assertEquals("ancienne", Files.readString(dossier.resolve("urgences-ancienne.db")));
        assertFalse(Files.exists(dossier.resolve("urgences.db")));
    }

    @Test
    void uneBaseDeDemonstrationExistanteEstGardee() throws Exception {
        System.setProperty("user.home", maison.toString());
        Path dossier = Files.createDirectories(maison.resolve("Urgences-donnees"));
        Files.writeString(dossier.resolve("urgences.db"), "mes donnees");
        Files.writeString(dossier.resolve("base-demo.txt"), "demo");
        Lanceur.preparerDonnees();
        assertEquals("mes donnees", Files.readString(dossier.resolve("urgences.db")));
        assertNull(System.getProperty("URGENCES_DONNEES_DEMO"));
    }

    @Test
    void chaquePosteASaPropreAdresse() {
        long comptes = Lanceur.POSTES.stream().filter(p -> p.chemin().equals("/")).map(Lanceur.Poste::hote)
                .distinct().count();
        assertEquals(10, comptes);
        assertEquals("http://127.0.0.8:8095/", Lanceur.POSTES.get(8).url());
    }
}
