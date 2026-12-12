package com.urgences.simulation;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.dao.PassageDao;
import com.urgences.dao.BoxDao;
import com.urgences.evenement.DiffuseurEvenements;
import com.urgences.modele.Administrateur;
import com.urgences.modele.Passage;
import com.urgences.modele.Role;
import com.urgences.modele.StatutPassage;
import com.urgences.serveur.ServeurUrgences;
import com.urgences.serveur.Services;
import com.urgences.service.ServiceAffectation;
import com.urgences.service.ServiceAuthentification;
import com.urgences.service.ServiceDossier;
import com.urgences.service.ServiceJournal;
import com.urgences.service.ServiceStatistiques;
import com.urgences.service.ServiceTriage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

import static com.urgences.Fabrique.nouvelleBase;
import static org.junit.jupiter.api.Assertions.*;

/** Simulation accélérée contre un vrai serveur : le système reste cohérent sous charge. */
class SimulationTest {

    @TempDir
    Path dossier;

    @Test
    void sousChargeAucuneErreurEtDesDonneesCoherentes() throws Exception {
        BaseDeDonnees bdd = nouvelleBase(dossier);
        Clock horloge = Clock.systemDefaultZone();
        DiffuseurEvenements diffuseur = new DiffuseurEvenements();
        ServiceTriage triage = new ServiceTriage(bdd, diffuseur, horloge);
        ServiceAuthentification auth = new ServiceAuthentification(bdd, 1_000);
        auth.creerAdminSiAbsent("Admin2026!".toCharArray());
        Administrateur admin = (Administrateur) auth.connecter("admin", "Admin2026!".toCharArray());
        auth.creerUtilisateur(admin, "ioa", "Infirmiere1".toCharArray(), Role.INFIRMIER, "MARTIN", "Sophie");
        for (int i = 1; i <= 4; i++) {
            auth.creerUtilisateur(admin, "doc" + i, "Medecin123".toCharArray(), Role.MEDECIN, "MEDECIN", "N" + i);
        }
        ServeurUrgences serveur = new ServeurUrgences(0, new Services(triage,
                new ServiceAffectation(bdd, triage, diffuseur, horloge), auth,
                new ServiceStatistiques(bdd), new ServiceJournal(bdd), diffuseur, new ServiceDossier(bdd, horloge)));
        serveur.demarrer();

        Rapport r;
        try {
            // 600 arrivées par heure simulée, une heure simulée = 3 s : environ 2 arrivées toutes les 20 ms
            r = new Simulation("localhost", serveur.getPort(), new Simulation.Compte("ioa", "Infirmiere1"),
                    List.of(new Simulation.Compte("doc1", "Medecin123"), new Simulation.Compte("doc2", "Medecin123"),
                            new Simulation.Compte("doc3", "Medecin123"), new Simulation.Compte("doc4", "Medecin123")),
                    600, 1200, 42).executer(4);
        } finally {
            serveur.arreter();
        }

        System.out.println(r.texte());
        assertEquals(0, r.erreurs(), r.texte());
        assertTrue(r.arrivees() > 50, r.texte());
        assertTrue(r.sorties() > 0, r.texte());

        // Cohérence de la base après la tempête
        List<Passage> tous = bdd.lire(c -> new PassageDao().trouverTous(c));
        long enSoins = tous.stream().filter(p -> p.getStatut() == StatutPassage.EN_SOINS).count();
        long termines = tous.stream().filter(p -> p.getStatut() == StatutPassage.TERMINE).count();
        long occupes = bdd.lire(c -> new BoxDao().trouverTous(c)).stream().filter(b -> !b.isLibre()).count();
        assertEquals(r.arrivees(), tous.size());
        assertEquals(r.sorties(), termines);
        assertEquals(r.prisesEnCharge(), enSoins + termines);
        assertEquals(enSoins, occupes, "un box occupé par patient en soins, ni plus ni moins");
        assertTrue(occupes <= 6);
    }
}
