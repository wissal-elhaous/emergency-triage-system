package com.urgences.serveur;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.evenement.DiffuseurEvenements;
import com.urgences.modele.Administrateur;
import com.urgences.modele.Role;
import com.urgences.service.ServiceAffectation;
import com.urgences.service.ServiceAuthentification;
import com.urgences.service.ServiceDossier;
import com.urgences.service.ServiceJournal;
import com.urgences.service.ServiceStatistiques;
import com.urgences.service.ServiceTriage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.urgences.Fabrique.nouvelleBase;
import static org.junit.jupiter.api.Assertions.*;

/** Tests de bout en bout : un vrai serveur TCP, de vrais clients connectés sur localhost. */
class ServeurUrgencesTest {

    @TempDir
    Path dossier;

    private ServeurUrgences serveur;
    private DiffuseurEvenements diffuseur;
    private final List<ClientDeTest> clients = new ArrayList<>();

    @BeforeEach
    void demarrer() throws Exception {
        BaseDeDonnees bdd = nouvelleBase(dossier);
        Clock horloge = Clock.systemDefaultZone();
        diffuseur = new DiffuseurEvenements();
        ServiceTriage triage = new ServiceTriage(bdd, diffuseur, horloge);
        ServiceAuthentification auth = new ServiceAuthentification(bdd, 1_000);
        auth.creerAdminSiAbsent("Admin2026!".toCharArray());
        Administrateur admin = (Administrateur) auth.connecter("admin", "Admin2026!".toCharArray());
        auth.creerUtilisateur(admin, "ioa", "Infirmiere1".toCharArray(), Role.INFIRMIER, "MARTIN", "Sophie");
        auth.creerUtilisateur(admin, "doc", "Medecin123".toCharArray(), Role.MEDECIN, "BENALI", "Karim");

        serveur = new ServeurUrgences(0, new Services(triage,
                new ServiceAffectation(bdd, triage, diffuseur, horloge), auth,
                new ServiceStatistiques(bdd), new ServiceJournal(bdd), diffuseur, new ServiceDossier(bdd, horloge)));
        serveur.demarrer();
    }

    @AfterEach
    void arreter() throws Exception {
        for (ClientDeTest c : clients) {
            c.close();
        }
        serveur.arreter();
    }

    private ClientDeTest client() throws Exception {
        ClientDeTest c = new ClientDeTest(serveur.getPort());
        clients.add(c);
        return c;
    }

    private ClientDeTest connecte(String login, String mdp) throws Exception {
        ClientDeTest c = client();
        assertEquals("OK", c.requete("CONNEXION", login, mdp).get(0));
        return c;
    }

    @Test
    void uneCommandeAvantConnexionEstRefusee() throws Exception {
        List<String> r = client().requete("FILE");
        assertEquals(List.of("ERR", "1", "NON_AUTHENTIFIE"), r.subList(0, 3));
    }

    @Test
    void laConnexionRenvoieLIdentiteEtLeRole() throws Exception {
        List<String> r = client().requete("CONNEXION", "ioa", "Infirmiere1");
        assertEquals("OK", r.get(0));
        assertEquals(List.of("INFIRMIER", "MARTIN", "Sophie"), r.subList(3, 6));
    }

    @Test
    void unMauvaisMotDePasseEstRefuse() throws Exception {
        assertEquals("IDENTIFIANTS_INVALIDES", client().requete("CONNEXION", "ioa", "faux").get(2));
    }

    @Test
    void lesRequetesMalFormeesSontSignalees() throws Exception {
        ClientDeTest c = connecte("ioa", "Infirmiere1");
        assertEquals("REQUETE_INVALIDE", c.requete("DANSER").get(2));
        assertEquals("REQUETE_INVALIDE", c.requete("TRIER", "1").get(2));
        assertEquals("REQUETE_INVALIDE", c.requete("TRIER", "abc", "2").get(2));
        assertEquals("REQUETE_INVALIDE", c.requete("TRIER", "1", "9").get(2));
        assertEquals(List.of("ERR", "0", "REQUETE_INVALIDE"), c.brut("n'importe quoi").subList(0, 3));
        assertEquals("OK", c.requete("PING").get(0), "la connexion reste utilisable");
    }

    @Test
    void chaqueRoleNAccedeQuASesCommandes() throws Exception {
        ClientDeTest medecin = connecte("doc", "Medecin123");
        ClientDeTest ioa = connecte("ioa", "Infirmiere1");
        assertEquals("INTERDIT", medecin.requete("ARRIVEE", "X", "Y", "", "", "motif").get(2));
        assertEquals("INTERDIT", ioa.requete("APPELER_SUIVANT").get(2));
        assertEquals("INTERDIT", ioa.requete("JOURNAL", 10).get(2));
        assertEquals("INTERDIT", medecin.requete("CREER_UTILISATEUR", "a", "b", "MEDECIN", "c", "d").get(2));
    }

    @Test
    void scenarioCompletDeLArriveeALaSortie() throws Exception {
        ClientDeTest ioa = connecte("ioa", "Infirmiere1");
        ClientDeTest medecin = connecte("doc", "Medecin123");

        // L'infirmière enregistre et trie une patiente
        List<String> arrivee = ioa.requete("ARRIVEE", "Dupont", "Marie", "1985-03-12", "F",
                "douleur thoracique | sueurs");
        assertEquals("OK", arrivee.get(0));
        String passageId = arrivee.get(2);
        assertEquals(1, ioa.liste("A_TRIER").size());
        assertEquals("OK", ioa.requete("TRIER", passageId, 2).get(0));
        assertTrue(ioa.liste("A_TRIER").isEmpty());

        // Le médecin est prévenu sans rien demander
        medecin.attendreEvenements(2);
        assertEquals("ARRIVEE", medecin.evenements.get(0).get(1));
        assertEquals("TRIAGE", medecin.evenements.get(1).get(1));
        assertEquals(passageId, medecin.evenements.get(1).get(2));

        // Il voit la file, avec le motif intact malgré le « | »
        List<List<String>> file = medecin.liste("FILE");
        assertEquals(1, file.size());
        assertEquals(List.of(passageId, "DUPONT", "Marie", "2", "Orange"), file.get(0).subList(0, 5));
        assertEquals("douleur thoracique | sueurs", file.get(0).get(6));

        // Il appelle la patiente, qui est installée en box 1
        List<String> appel = medecin.requete("APPELER_SUIVANT");
        assertEquals(List.of("OK", appel.get(1), passageId, "Box 1", "DUPONT", "Marie"), appel.subList(0, 6));
        assertEquals(1, medecin.liste("MES_PATIENTS").size());
        assertEquals("0", medecin.liste("BOXES").get(0).get(2), "box 1 occupé");
        assertEquals("AUCUN_PATIENT", medecin.requete("APPELER_SUIVANT").get(2));

        // Il clôture le passage : le box se libère
        assertEquals("OK", medecin.requete("CLOTURER", passageId, "3", "hospitalisation").get(0));
        assertEquals("1", medecin.liste("BOXES").get(0).get(2), "box 1 libre");
        assertTrue(medecin.liste("MES_PATIENTS").isEmpty());

        List<List<String>> stats = medecin.liste("STATS", LocalDate.now());
        assertEquals(5, stats.size());
        assertEquals(List.of("2", "1"), stats.get(1).subList(0, 2), "1 patient orange pris en charge");
    }

    @Test
    void lAdministrateurCreeUnCompteEtConsulteLeJournal() throws Exception {
        ClientDeTest admin = connecte("admin", "Admin2026!");
        assertEquals("OK", admin.requete("CREER_UTILISATEUR", "snaji", "Medecin456", "MEDECIN", "NAJI", "Salma").get(0));
        assertEquals("DEJA_EXISTANT",
                admin.requete("CREER_UTILISATEUR", "snaji", "Medecin456", "MEDECIN", "NAJI", "Salma").get(2));
        assertEquals("MEDECIN", connecte("snaji", "Medecin456").requete("CONNEXION", "snaji", "Medecin456").get(3));

        List<List<String>> journal = admin.liste("JOURNAL", 5);
        assertEquals(5, journal.size());
        assertEquals("CONNEXION", journal.get(0).get(2));
    }

    @Test
    void laDeconnexionFermeLaSocketEtDesabonne() throws Exception {
        ClientDeTest c = connecte("ioa", "Infirmiere1");
        assertEquals(1, diffuseur.nombreObservateurs());
        assertEquals("OK", c.requete("DECONNEXION").get(0));
        assertTrue(c.estFermeParLeServeur());
        Thread.sleep(100);
        assertEquals(0, diffuseur.nombreObservateurs());
    }

    @Test
    void unClientQuiDisparaitNeGenePasLesAutres() throws Exception {
        ClientDeTest parti = connecte("doc", "Medecin123");
        ClientDeTest ioa = connecte("ioa", "Infirmiere1");
        parti.close();                                   // coupure brutale, sans DECONNEXION
        Thread.sleep(200);

        assertEquals("OK", ioa.requete("ARRIVEE", "A", "B", "", "", "chute").get(0));
        assertEquals(1, diffuseur.nombreObservateurs());
        assertEquals(1, serveur.nombreClients());
    }

    /** 10 infirmiers connectés en même temps enregistrent et trient 5 patients chacun. */
    @Test
    void dixClientsSimultanes() throws Exception {
        List<ClientDeTest> infirmiers = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            infirmiers.add(connecte("ioa", "Infirmiere1"));
        }
        ExecutorService pool = Executors.newFixedThreadPool(10);
        CountDownLatch depart = new CountDownLatch(1);
        List<Future<?>> taches = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            ClientDeTest c = infirmiers.get(i);
            int k = i;
            taches.add(pool.submit(() -> {
                depart.await();
                for (int j = 0; j < 5; j++) {
                    List<String> a = c.requete("ARRIVEE", "P" + k + "_" + j, "Test", "", "", "motif");
                    assertEquals("OK", a.get(0));
                    assertEquals("OK", c.requete("TRIER", a.get(2), 1 + (j % 5)).get(0));
                }
                return null;
            }));
        }
        depart.countDown();
        for (Future<?> t : taches) {
            t.get();
        }
        pool.shutdown();

        List<List<String>> file = infirmiers.get(0).liste("FILE");
        assertEquals(50, file.size());
        for (int i = 0; i < 10; i++) {
            assertEquals("Rouge", file.get(i).get(4));
        }
        // chaque client a reçu les 100 notifications (50 arrivées + 50 tris), sans ligne mélangée
        for (ClientDeTest c : infirmiers) {
            c.attendreEvenements(100);
            assertEquals(100, c.evenements.size());
        }
    }
}
