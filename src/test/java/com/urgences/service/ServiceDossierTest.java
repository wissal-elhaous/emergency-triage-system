package com.urgences.service;

import com.urgences.dao.JournalDao;
import com.urgences.dao.PatientDao;
import com.urgences.dao.UtilisateurDao;
import com.urgences.modele.AgentAccueil;
import com.urgences.modele.Ccmu;
import com.urgences.modele.Constantes;
import com.urgences.modele.Couverture;
import com.urgences.modele.EvaluationTri;
import com.urgences.modele.ModeArrivee;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Orientation;
import com.urgences.modele.Passage;
import com.urgences.modele.Patient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ServiceDossierTest {

    @TempDir
    Path dossier;

    private ContexteService ctx;
    private ServiceDossier dossiers;
    private AgentAccueil agent;

    @BeforeEach
    void preparer() throws SQLException {
        ctx = new ContexteService(dossier);
        dossiers = new ServiceDossier(ctx.bdd, ctx.horloge);
        agent = new AgentAccueil(0, "accueil", "h", "s", "IDRISSI", "Leila", true);
        ctx.bdd.transaction(c -> new UtilisateurDao().inserer(c, agent));
    }

    private Patient nouveauPatient() {
        Patient p = new Patient(0, "Bennani", "Fatima", LocalDate.of(1948, 11, 23), "F", null);
        p.renseignerAdministratif("BK123456", "0612345678", "12 rue Atlas, Fès", "Bennani Omar", "0698765432",
                Couverture.AMO_TADAMON, "T-998877");
        return p;
    }

    private Passage parcoursComplet(Patient p, String diagnostic) throws SQLException {
        Passage passage = ctx.triage.enregistrerArrivee(p, "Dyspnée", ModeArrivee.SAMU, agent);
        ctx.triage.trier(passage.getId(), NiveauTri.ORANGE, ctx.ioa,
                new Constantes(150, 90, 112, 28, 89, 38.2, 4, 15, null), "Polypnée");
        Affectation a = ctx.affectation.appelerPatientSuivant(ctx.medecin);
        dossiers.observer(a.passage().getId(), "Crépitants bilatéraux. Radio thorax demandée.", ctx.medecin);
        ctx.affectation.cloturerPassage(a.passage().getId(), Ccmu.TROIS, Orientation.HOSPITALISATION,
                diagnostic, ctx.medecin);
        return passage;
    }

    @Test
    void lAgentEnregistreLaFicheAdministrativeComplete() throws SQLException {
        Passage passage = ctx.triage.enregistrerArrivee(nouveauPatient(), "Dyspnée", ModeArrivee.SAMU, agent);
        Patient relu = ctx.bdd.lire(c -> new PatientDao().trouverParId(c, passage.getPatient().getId())).orElseThrow();
        assertEquals("BK123456", relu.getCin());
        assertEquals(Couverture.AMO_TADAMON, relu.getCouverture());
        assertEquals("Bennani Omar", relu.getContactNom());
        assertEquals(ModeArrivee.SAMU, ctx.triage.arriveesDuJour().get(0).getModeArrivee());
        assertEquals(Long.valueOf(agent.getId()), ctx.triage.arriveesDuJour().get(0).getEnregistrePar());
    }

    @Test
    void leDossierConserveTousLesPassagesDuPatient() throws SQLException {
        Patient p = nouveauPatient();
        parcoursComplet(p, "Pneumopathie");
        // Deuxième venue, quelques jours plus tard : on retrouve le patient par sa CIN
        Patient connu = dossiers.rechercher("bk123456").get(0);
        assertEquals(p.getId(), connu.getId());
        ctx.triage.enregistrerArrivee(connu, "Fièvre", ModeArrivee.MOYENS_PERSONNELS, agent);

        ServiceDossier.Dossier d = dossiers.dossier(p.getId(), ctx.medecin);
        assertEquals(2, d.passages().size());
        assertEquals("Pneumopathie", d.passages().get(1).getDiagnostic());
    }

    @Test
    void unPatientDejaPresentNePeutPasEtreEnregistreDeuxFois() throws SQLException {
        Patient p = nouveauPatient();
        ctx.triage.enregistrerArrivee(p, "Dyspnée", ModeArrivee.SAMU, agent);
        ErreurMetier e = assertThrows(ErreurMetier.class,
                () -> ctx.triage.enregistrerArrivee(p, "Dyspnée", ModeArrivee.SAMU, agent));
        assertEquals(ErreurMetier.Code.ETAT_INVALIDE, e.getCode());
    }

    @Test
    void lesConstantesEtLesObservationsSontConservees() throws SQLException {
        Passage passage = parcoursComplet(nouveauPatient(), "Pneumopathie");
        List<EvaluationTri> evals = dossiers.evaluations(passage.getId(), ctx.ioa);
        assertEquals(1, evals.size());
        assertEquals(Integer.valueOf(89), evals.get(0).constantes().saturation());
        assertEquals(Double.valueOf(38.2), evals.get(0).constantes().temperature());
        assertEquals("Polypnée", evals.get(0).commentaire());
        assertEquals("Crépitants bilatéraux. Radio thorax demandée.",
                dossiers.observations(passage.getId(), ctx.medecin).get(0).texte());
    }

    @Test
    void unDossierClotureNeSeModifiePlus() throws SQLException {
        Passage passage = parcoursComplet(nouveauPatient(), null);
        ErreurMetier e = assertThrows(ErreurMetier.class,
                () -> dossiers.observer(passage.getId(), "Ajout tardif", ctx.medecin));
        assertEquals(ErreurMetier.Code.ETAT_INVALIDE, e.getCode());
    }

    @Test
    void lesAntecedentsNEcrasentPasLAdministratifEtInversement() throws SQLException {
        Patient p = nouveauPatient();
        ctx.triage.enregistrerArrivee(p, "Dyspnée", ModeArrivee.SAMU, agent);
        dossiers.mettreAJourAntecedents(p.getId(), "O+", "Pénicilline", "BPCO, HTA", "Ventoline", ctx.ioa);

        Patient relu = ctx.bdd.lire(c -> new PatientDao().trouverParId(c, p.getId())).orElseThrow();
        assertEquals("Pénicilline", relu.getAllergies());
        assertEquals("BK123456", relu.getCin(), "l'administratif est intact");

        // L'accueil met à jour le téléphone : les allergies restent
        relu.renseignerAdministratif("BK123456", "0700000000", null, null, null, Couverture.AMO_CNSS, null);
        ctx.bdd.transaction(c -> {
            new PatientDao().mettreAJourAdministratif(c, relu);
            return null;
        });
        Patient final2 = ctx.bdd.lire(c -> new PatientDao().trouverParId(c, p.getId())).orElseThrow();
        assertEquals("Pénicilline", final2.getAllergies());
        assertEquals("0700000000", final2.getTelephone());
    }

    @Test
    void chaqueOuvertureDeDossierEstJournalisee() throws SQLException {
        Patient p = nouveauPatient();
        ctx.triage.enregistrerArrivee(p, "Dyspnée", ModeArrivee.SAMU, agent);
        dossiers.dossier(p.getId(), ctx.medecin);
        var derniere = ctx.bdd.lire(c -> new JournalDao().dernieres(c, 1)).get(0);
        assertEquals("CONSULTATION_DOSSIER", derniere.action());
        assertEquals(Long.valueOf(ctx.medecin.getId()), derniere.utilisateurId());
    }

    @Test
    void laRechercheExigeAuMoinsDeuxCaracteres() {
        assertThrows(ErreurMetier.class, () -> dossiers.rechercher("a"));
    }
}
