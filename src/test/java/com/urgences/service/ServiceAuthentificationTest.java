package com.urgences.service;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.dao.JournalDao;
import com.urgences.dao.UtilisateurDao;
import com.urgences.modele.Administrateur;
import com.urgences.modele.EntreeJournal;
import com.urgences.modele.Infirmier;
import com.urgences.modele.Role;
import com.urgences.modele.Utilisateur;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Base64;
import java.util.List;

import static com.urgences.Fabrique.nouvelleBase;
import static org.junit.jupiter.api.Assertions.*;

class ServiceAuthentificationTest {

    @TempDir
    Path dossier;

    private BaseDeDonnees bdd;
    private ServiceAuthentification auth;
    private Administrateur admin;

    @BeforeEach
    void preparer() throws SQLException {
        bdd = nouvelleBase(dossier);
        auth = new ServiceAuthentification(bdd, 1_000);   // peu d'itérations : tests rapides
        assertTrue(auth.creerAdminSiAbsent("Admin2026!".toCharArray()));
        admin = (Administrateur) auth.connecter("admin", "Admin2026!".toCharArray());
    }

    @Test
    void leCompteAdminNEstCreeQuUneFois() throws SQLException {
        assertFalse(auth.creerAdminSiAbsent("autreMotDePasse".toCharArray()));
    }

    @Test
    void unUtilisateurCreeSePeutConnecter() throws SQLException {
        auth.creerUtilisateur(admin, "smartin", "Infirmiere1".toCharArray(), Role.INFIRMIER, "MARTIN", "Sophie");
        Utilisateur u = auth.connecter("smartin", "Infirmiere1".toCharArray());
        assertTrue(u instanceof Infirmier);
        assertEquals("Sophie MARTIN", u.getNomComplet());
    }

    @Test
    void leMotDePasseNEstPasStockeEnClair() throws SQLException {
        Utilisateur u = auth.creerUtilisateur(admin, "smartin", "Infirmiere1".toCharArray(),
                Role.INFIRMIER, "MARTIN", "Sophie");
        assertFalse(u.getHashMdp().contains("Infirmiere1"));
        assertTrue(u.getHashMdp().startsWith("pbkdf2-sha256$1000$"));
        assertEquals(16, Base64.getDecoder().decode(u.getSel()).length);
    }

    @Test
    void deuxComptesAvecLeMemeMotDePasseOntDesEmpreintesDifferentes() throws SQLException {
        Utilisateur a = auth.creerUtilisateur(admin, "user1", "MemeMotDePasse".toCharArray(), Role.MEDECIN, "A", "A");
        Utilisateur b = auth.creerUtilisateur(admin, "user2", "MemeMotDePasse".toCharArray(), Role.MEDECIN, "B", "B");
        assertNotEquals(a.getHashMdp(), b.getHashMdp());     // grâce au sel aléatoire
    }

    @Test
    void unMauvaisMotDePasseOuUnLoginInconnuDonnentLaMemeErreur() throws SQLException {
        auth.creerUtilisateur(admin, "smartin", "Infirmiere1".toCharArray(), Role.INFIRMIER, "MARTIN", "Sophie");
        ErreurMetier mauvaisMdp = assertThrows(ErreurMetier.class,
                () -> auth.connecter("smartin", "mauvais".toCharArray()));
        ErreurMetier inconnu = assertThrows(ErreurMetier.class,
                () -> auth.connecter("personne", "mauvais".toCharArray()));
        assertEquals(ErreurMetier.Code.IDENTIFIANTS_INVALIDES, mauvaisMdp.getCode());
        assertEquals(mauvaisMdp.getMessage(), inconnu.getMessage());
    }

    @Test
    void unCompteDesactiveNePeutPlusSeConnecter() throws SQLException {
        Utilisateur u = auth.creerUtilisateur(admin, "smartin", "Infirmiere1".toCharArray(),
                Role.INFIRMIER, "MARTIN", "Sophie");
        u.setActif(false);
        bdd.transaction(c -> {
            new UtilisateurDao().mettreAJour(c, u);
            return null;
        });
        assertThrows(ErreurMetier.class, () -> auth.connecter("smartin", "Infirmiere1".toCharArray()));
    }

    @Test
    void leTableauDuMotDePasseEstEffaceApresUsage() throws SQLException {
        char[] mdp = "Admin2026!".toCharArray();
        auth.connecter("admin", mdp);
        for (char ch : mdp) {
            assertEquals('\0', ch);
        }
    }

    @Test
    void lesReglesDeCreationSontVerifiees() {
        assertEquals(ErreurMetier.Code.REQUETE_INVALIDE, assertThrows(ErreurMetier.class, () ->
                auth.creerUtilisateur(admin, "x", "MotDePasse1".toCharArray(), Role.MEDECIN, "A", "B")).getCode());
        assertEquals(ErreurMetier.Code.REQUETE_INVALIDE, assertThrows(ErreurMetier.class, () ->
                auth.creerUtilisateur(admin, "medecin1", "court".toCharArray(), Role.MEDECIN, "A", "B")).getCode());
        assertEquals(ErreurMetier.Code.DEJA_EXISTANT, assertThrows(ErreurMetier.class, () ->
                auth.creerUtilisateur(admin, "admin", "MotDePasse1".toCharArray(), Role.MEDECIN, "A", "B")).getCode());
    }

    @Test
    void lesConnexionsSontJournalisees() throws SQLException {
        assertThrows(ErreurMetier.class, () -> auth.connecter("admin", "faux".toCharArray()));
        List<EntreeJournal> dernieres = bdd.lire(c -> new JournalDao().dernieres(c, 3));
        assertEquals("ECHEC_CONNEXION", dernieres.get(0).action());
        assertEquals("CONNEXION", dernieres.get(1).action());
    }

    @Test
    void leNombreDIterationsParDefautSuitLaRecommandationOwasp() {
        assertEquals(600_000, ServiceAuthentification.ITERATIONS_PAR_DEFAUT);
    }
}
