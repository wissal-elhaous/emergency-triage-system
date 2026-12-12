package com.urgences.service;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.modele.Administrateur;
import com.urgences.modele.Role;
import com.urgences.modele.Utilisateur;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;

import static com.urgences.Fabrique.nouvelleBase;
import static org.junit.jupiter.api.Assertions.*;

class GestionComptesTest {

    @TempDir
    Path dossier;

    private ServiceAuthentification auth;
    private Administrateur admin;
    private Utilisateur ioa;

    @BeforeEach
    void preparer() throws SQLException {
        BaseDeDonnees bdd = nouvelleBase(dossier);
        auth = new ServiceAuthentification(bdd, 1_000);
        auth.creerAdminSiAbsent("Admin2026!".toCharArray());
        admin = (Administrateur) auth.connecter("admin", "Admin2026!".toCharArray());
        ioa = auth.creerUtilisateur(admin, "ioa", "Infirmiere1".toCharArray(), Role.INFIRMIER, "MARTIN", "Sophie");
    }

    @Test
    void laListeDonneLesComptesEtLeurDerniereConnexion() throws SQLException {
        List<ServiceAuthentification.Compte> comptes = auth.listerComptes(admin);
        assertEquals(2, comptes.size());
        ServiceAuthentification.Compte compteIoa = comptes.stream()
                .filter(c -> c.utilisateur().getLogin().equals("ioa")).findFirst().orElseThrow();
        assertNull(compteIoa.derniereConnexion(), "jamais connectée");
        auth.connecter("ioa", "Infirmiere1".toCharArray());
        compteIoa = auth.listerComptes(admin).stream()
                .filter(c -> c.utilisateur().getLogin().equals("ioa")).findFirst().orElseThrow();
        assertNotNull(compteIoa.derniereConnexion());
    }

    @Test
    void unMotDePasseOublieEstRemplacePar() throws SQLException {
        auth.reinitialiserMotDePasse(admin, ioa.getId(), "Provisoire9".toCharArray());
        assertThrows(ErreurMetier.class, () -> auth.connecter("ioa", "Infirmiere1".toCharArray()));
        assertEquals("ioa", auth.connecter("ioa", "Provisoire9".toCharArray()).getLogin());
    }

    @Test
    void unMotDePasseTropCourtEstRefuse() {
        ErreurMetier e = assertThrows(ErreurMetier.class,
                () -> auth.reinitialiserMotDePasse(admin, ioa.getId(), "court".toCharArray()));
        assertEquals(ErreurMetier.Code.REQUETE_INVALIDE, e.getCode());
    }

    @Test
    void unCompteDesactiveNePeutPlusSeConnecterPuisEstReactive() throws SQLException {
        auth.changerEtat(admin, ioa.getId(), false);
        assertFalse(auth.estActif(ioa.getId()));
        assertThrows(ErreurMetier.class, () -> auth.connecter("ioa", "Infirmiere1".toCharArray()));
        auth.changerEtat(admin, ioa.getId(), true);
        assertEquals("ioa", auth.connecter("ioa", "Infirmiere1".toCharArray()).getLogin());
    }

    @Test
    void onNePeutPasDesactiverSonPropreCompteNiLeDernierAdmin() throws SQLException {
        assertEquals(ErreurMetier.Code.INTERDIT,
                assertThrows(ErreurMetier.class, () -> auth.changerEtat(admin, admin.getId(), false)).getCode());
        Administrateur second = (Administrateur) auth.creerUtilisateur(admin, "admin2", "Admin2027!".toCharArray(),
                Role.ADMIN, "CHEF", "Service");
        auth.changerEtat(second, admin.getId(), false);                 // il reste « admin2 »
        assertEquals(ErreurMetier.Code.INTERDIT,
                assertThrows(ErreurMetier.class, () -> auth.changerEtat(second, second.getId(), false)).getCode());
    }

    @Test
    void chacunChangeSonMotDePasseEnDonnantLAncien() throws SQLException {
        ErreurMetier e = assertThrows(ErreurMetier.class,
                () -> auth.changerSonMotDePasse(ioa, "mauvais".toCharArray(), "Nouveau2026".toCharArray()));
        assertEquals(ErreurMetier.Code.IDENTIFIANTS_INVALIDES, e.getCode());
        auth.changerSonMotDePasse(ioa, "Infirmiere1".toCharArray(), "Nouveau2026".toCharArray());
        assertEquals("ioa", auth.connecter("ioa", "Nouveau2026".toCharArray()).getLogin());
    }
}
