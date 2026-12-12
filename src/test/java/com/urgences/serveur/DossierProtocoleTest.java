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
import java.util.ArrayList;
import java.util.List;

import static com.urgences.Fabrique.nouvelleBase;
import static org.junit.jupiter.api.Assertions.*;

/** Accueil administratif, tri avec constantes et dossier médical, à travers le protocole. */
class DossierProtocoleTest {

    @TempDir
    Path dossier;

    private ServeurUrgences serveur;
    private final List<ClientDeTest> clients = new ArrayList<>();

    @BeforeEach
    void demarrer() throws Exception {
        BaseDeDonnees bdd = nouvelleBase(dossier);
        Clock horloge = Clock.systemDefaultZone();
        DiffuseurEvenements diffuseur = new DiffuseurEvenements();
        ServiceTriage triage = new ServiceTriage(bdd, diffuseur, horloge);
        ServiceAuthentification auth = new ServiceAuthentification(bdd, 1_000);
        auth.creerAdminSiAbsent("Admin2026!".toCharArray());
        Administrateur admin = (Administrateur) auth.connecter("admin", "Admin2026!".toCharArray());
        auth.creerUtilisateur(admin, "accueil", "Accueil123".toCharArray(), Role.AGENT_ACCUEIL, "IDRISSI", "Leila");
        auth.creerUtilisateur(admin, "ioa", "Infirmiere1".toCharArray(), Role.INFIRMIER, "MARTIN", "Sophie");
        auth.creerUtilisateur(admin, "doc", "Medecin123".toCharArray(), Role.MEDECIN, "BENALI", "Karim");
        serveur = new ServeurUrgences(0, new Services(triage, new ServiceAffectation(bdd, triage, diffuseur, horloge),
                auth, new ServiceStatistiques(bdd), new ServiceJournal(bdd), diffuseur, new ServiceDossier(bdd, horloge)));
        serveur.demarrer();
    }

    @AfterEach
    void arreter() throws Exception {
        for (ClientDeTest c : clients) {
            c.close();
        }
        serveur.arreter();
    }

    private ClientDeTest connecte(String login, String mdp) throws Exception {
        ClientDeTest c = new ClientDeTest(serveur.getPort());
        clients.add(c);
        assertEquals("OK", c.requete("CONNEXION", login, mdp).get(0));
        return c;
    }

    private List<String> arriveeComplete(ClientDeTest c) throws Exception {
        return c.requete("ARRIVEE", "Bennani", "Fatima", "1948-11-23", "F", "Dyspnée",
                "BK123456", "0612345678", "12 rue Atlas, Fès", "Bennani Omar", "0698765432",
                "AMO_TADAMON", "T-998877", "SAMU", "");
    }

    @Test
    void lesFilieresPassentParLeProtocole() throws Exception {
        ClientDeTest admin = connecte("admin", "Admin2026!");
        ClientDeTest accueil = connecte("accueil", "Accueil123");
        ClientDeTest ioa = connecte("ioa", "Infirmiere1");
        ClientDeTest doc = connecte("doc", "Medecin123");

        String idDoc = admin.liste("COMPTES").stream().filter(l -> l.get(1).equals("doc")).findFirst().orElseThrow().get(0);
        assertEquals("INTERDIT", ioa.requete("FILIERES_MEDECIN", idDoc, "MEDECINE").get(2));
        assertEquals("OK", admin.requete("FILIERES_MEDECIN", idDoc, "TRAUMATOLOGIE,PEDIATRIE").get(0));
        assertEquals("TRAUMATOLOGIE,PEDIATRIE", admin.liste("COMPTES").stream()
                .filter(l -> l.get(1).equals("doc")).findFirst().orElseThrow().get(7));
        assertEquals(2, doc.liste("MES_FILIERES").size());
        assertEquals("REQUETE_INVALIDE", admin.requete("FILIERES_MEDECIN", idDoc, "CARDIOLOGIE").get(2));

        String passage = arriveeComplete(accueil).get(2);
        assertEquals("OK", ioa.requete("TRIER", passage, "3", "", "", "", "", "", "", "", "", "",
                "Entorse", "TRAUMATOLOGIE").get(0));
        assertEquals("TRAUMATOLOGIE", ioa.liste("FILE").get(0).get(10));
        assertEquals("OK", doc.requete("APPELER_SUIVANT").get(0));
        assertEquals("TRAUMATOLOGIE", doc.liste("MES_PATIENTS").get(0).get(7));
        List<List<String>> stats = admin.liste("STATS_FILIERES", java.time.LocalDate.now().toString());
        assertEquals(4, stats.size());
        assertEquals("1", stats.stream().filter(l -> l.get(0).equals("TRAUMATOLOGIE")).findFirst().orElseThrow().get(3));
    }

    @Test
    void parcoursAccueilTriDossierCloture() throws Exception {
        ClientDeTest accueil = connecte("accueil", "Accueil123");
        ClientDeTest ioa = connecte("ioa", "Infirmiere1");
        ClientDeTest doc = connecte("doc", "Medecin123");

        List<String> a = arriveeComplete(accueil);
        assertEquals("OK", a.get(0));
        String passage = a.get(2);
        String patient = a.get(3);
        assertEquals("ATTENTE_TRI", accueil.liste("ARRIVEES_JOUR").get(0).get(4));

        // L'IOA saisit des constantes : l'aide au tri signale la gravité
        List<String> suggestion = ioa.requete("SUGGERER_NIVEAU", "150", "90", "112", "28", "89", "38,2", "4", "15", "");
        assertEquals("2", suggestion.get(2));
        assertTrue(suggestion.size() > 3);
        assertEquals("OK", ioa.requete("TRIER", passage, 2, "150", "90", "112", "28", "89", "38,2", "4", "15", "",
                "Polypnée, tirage").get(0));
        assertEquals("OK", ioa.requete("ANTECEDENTS", patient, "O+", "Pénicilline", "BPCO", "Ventoline").get(0));

        List<List<String>> evals = doc.liste("EVALUATIONS", passage);
        assertEquals(List.of("2", "Sophie MARTIN", "Polypnée, tirage"), evals.get(0).subList(1, 4));
        assertEquals("89", evals.get(0).get(8));

        assertEquals("OK", doc.requete("APPELER_SUIVANT").get(0));
        assertEquals("OK", doc.requete("OBSERVER", passage, "Crépitants bilatéraux").get(0));
        assertEquals("Crépitants bilatéraux", doc.liste("OBSERVATIONS", passage).get(0).get(2));
        List<String> d = doc.requete("DOSSIER", patient);
        assertEquals("Pénicilline", d.get(11));
        assertEquals("AMO_TADAMON", d.get(9));

        assertEquals("OK", doc.requete("CLOTURER", passage, "3", "HOSPITALISATION", "Pneumopathie").get(0));
        List<List<String>> historique = doc.liste("HISTORIQUE", patient);
        assertEquals("Pneumopathie", historique.get(0).get(7));
    }

    @Test
    void leSecretMedicalEstRespecte() throws Exception {
        ClientDeTest accueil = connecte("accueil", "Accueil123");
        ClientDeTest admin = connecte("admin", "Admin2026!");
        String patient = arriveeComplete(accueil).get(3);
        String passage = accueil.liste("ARRIVEES_JOUR").get(0).get(0);

        for (ClientDeTest c : List.of(accueil, admin)) {
            assertEquals("INTERDIT", c.requete("DOSSIER", patient).get(2));
            assertEquals("INTERDIT", c.requete("HISTORIQUE", patient).get(2));
            assertEquals("INTERDIT", c.requete("EVALUATIONS", passage).get(2));
            assertEquals("INTERDIT", c.requete("ANTECEDENTS", patient, "A+", "", "", "").get(2));
        }
        assertEquals("INTERDIT", accueil.requete("TRIER", passage, 3).get(2), "l'accueil ne trie pas");
        assertEquals("INTERDIT", accueil.requete("FILE").get(2), "la file contient des niveaux de gravité");
        assertEquals("INTERDIT", admin.requete("RECHERCHE_PATIENT", "Benn").get(2));
    }

    @Test
    void unDossierPresqueVideSOuvreSansErreur() throws Exception {
        ClientDeTest ioa = connecte("ioa", "Infirmiere1");
        List<String> a = ioa.requete("ARRIVEE", "Tazi", "Omar", "", "", "Malaise");     // forme courte
        List<String> d = ioa.requete("DOSSIER", a.get(3));
        assertEquals("OK", d.get(0), d.toString());
        assertEquals("TAZI", d.get(3));
        assertEquals("", d.get(11), "allergies non renseignées");
        List<String> s = ioa.requete("SUGGERER_NIVEAU", "125", "", "", "", "98", "", "", "", "");
        assertEquals(List.of("OK", s.get(1), ""), s, "aucune suggestion");
    }

    @Test
    void lAdministrateurGereLesComptesEtUnCompteDesactiveEstDeconnecte() throws Exception {
        ClientDeTest admin = connecte("admin", "Admin2026!");
        ClientDeTest ioa = connecte("ioa", "Infirmiere1");
        List<List<String>> comptes = admin.liste("COMPTES");
        assertEquals(4, comptes.size());
        String idIoa = comptes.stream().filter(l -> l.get(1).equals("ioa")).findFirst().orElseThrow().get(0);
        assertEquals("INTERDIT", ioa.requete("COMPTES").get(2), "réservé à l'administration");

        assertEquals("OK", admin.requete("ETAT_COMPTE", idIoa, "0").get(0));
        assertEquals("NON_AUTHENTIFIE", ioa.requete("FILE").get(2), "session fermée aussitôt");
        assertEquals("OK", admin.requete("ETAT_COMPTE", idIoa, "1").get(0));
        assertEquals("OK", admin.requete("REINIT_MDP", idIoa, "Provisoire9").get(0));
        ClientDeTest retour = connecte("ioa", "Provisoire9");
        assertEquals("OK", retour.requete("CHANGER_MDP", "Provisoire9", "Personnel2026").get(0));
        connecte("ioa", "Personnel2026");
    }

    @Test
    void desConstantesImpossiblesSontRefusees() throws Exception {
        ClientDeTest accueil = connecte("accueil", "Accueil123");
        ClientDeTest ioa = connecte("ioa", "Infirmiere1");
        String passage = arriveeComplete(accueil).get(2);
        List<String> r = ioa.requete("TRIER", passage, 3, "1200", "", "", "", "", "", "", "", "", "");
        assertEquals("REQUETE_INVALIDE", r.get(2));
        assertTrue(r.get(3).contains("Tension systolique"));
    }

    @Test
    void lAccueilRetrouveUnPatientParSaCin() throws Exception {
        ClientDeTest accueil = connecte("accueil", "Accueil123");
        arriveeComplete(accueil);
        List<List<String>> trouves = accueil.liste("RECHERCHE_PATIENT", "bk123456");
        assertEquals(1, trouves.size());
        assertEquals("BENNANI", trouves.get(0).get(1));
        assertEquals("ETAT_INVALIDE", accueil.requete("ARRIVEE", "Bennani", "Fatima", "1948-11-23", "F", "Chute",
                "BK123456", "", "", "", "", "", "", "", trouves.get(0).get(0)).get(2), "déjà présente");
    }
}
