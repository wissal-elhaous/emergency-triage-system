package com.urgences.service;

import com.urgences.dao.PassageDao;
import com.urgences.evenement.TypeEvenement;
import com.urgences.modele.Box;
import com.urgences.modele.Ccmu;
import com.urgences.modele.Medecin;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Orientation;
import com.urgences.modele.Passage;
import com.urgences.modele.StatutPassage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.urgences.Fabrique.T0;
import static org.junit.jupiter.api.Assertions.*;

class ServiceAffectationTest {

    @TempDir
    Path dossier;

    private ContexteService ctx;

    @BeforeEach
    void preparer() throws SQLException {
        ctx = new ContexteService(dossier);
    }

    private Passage arriveeTriee(String nom, NiveauTri niveau) throws SQLException {
        Passage p = ctx.arrivee(nom);
        return ctx.triage.trier(p.getId(), niveau, ctx.ioa);
    }

    @Test
    void leMedecinRecoitLePatientLePlusUrgentDansUnBoxLibre() throws SQLException {
        arriveeTriee("VERT", NiveauTri.VERT);
        arriveeTriee("ORANGE", NiveauTri.ORANGE);
        ctx.horloge.avancer(7);

        Affectation a = ctx.affectation.appelerPatientSuivant(ctx.medecin);

        assertEquals("ORANGE", a.passage().getPatient().getNom());
        assertEquals(StatutPassage.EN_SOINS, a.passage().getStatut());
        assertEquals(T0.plusMinutes(7), a.passage().getDatePriseEnCharge());
        assertEquals("Box 1", a.box().getNom());
        assertEquals(1, ctx.triage.tailleFile());
        assertFalse(ctx.affectation.etatBoxes().get(0).isLibre());
        assertEquals(1, ctx.affectation.patientsEnSoins(ctx.medecin).size());
    }

    @Test
    void fileVideSignaleeAuMedecin() {
        ErreurMetier e = assertThrows(ErreurMetier.class,
                () -> ctx.affectation.appelerPatientSuivant(ctx.medecin));
        assertEquals(ErreurMetier.Code.AUCUN_PATIENT, e.getCode());
    }

    @Test
    void sansBoxLibreLePatientResteDansLaFile() throws SQLException {
        for (int i = 0; i < 7; i++) {
            arriveeTriee("P" + i, NiveauTri.JAUNE);
        }
        for (int i = 0; i < 6; i++) {
            ctx.affectation.appelerPatientSuivant(ctx.medecin);
        }
        ErreurMetier e = assertThrows(ErreurMetier.class,
                () -> ctx.affectation.appelerPatientSuivant(ctx.medecin));
        assertEquals(ErreurMetier.Code.AUCUN_BOX, e.getCode());
        assertEquals(1, ctx.triage.tailleFile());
        assertEquals(StatutPassage.EN_ATTENTE, ctx.triage.fileTriee().get(0).getStatut());
    }

    @Test
    void laClotureLibereLeBox() throws SQLException {
        arriveeTriee("DUPONT", NiveauTri.JAUNE);
        Affectation a = ctx.affectation.appelerPatientSuivant(ctx.medecin);
        ctx.horloge.avancer(60);

        ctx.affectation.cloturerPassage(a.passage().getId(), Ccmu.DEUX, Orientation.DOMICILE, ctx.medecin);

        Passage enBase = ctx.bdd.lire(c -> new PassageDao().trouverParId(c, a.passage().getId())).orElseThrow();
        assertEquals(StatutPassage.TERMINE, enBase.getStatut());
        assertEquals(Ccmu.DEUX, enBase.getCcmu());
        assertTrue(ctx.affectation.etatBoxes().get(0).isLibre());
        assertEquals(TypeEvenement.BOX_LIBERE, ctx.evenements.get(ctx.evenements.size() - 1).type());
    }

    @Test
    void seulLeMedecinEnChargePeutCloturer() throws SQLException {
        arriveeTriee("DUPONT", NiveauTri.JAUNE);
        Affectation a = ctx.affectation.appelerPatientSuivant(ctx.medecin);
        ErreurMetier e = assertThrows(ErreurMetier.class, () -> ctx.affectation.cloturerPassage(
                a.passage().getId(), Ccmu.UN, Orientation.DOMICILE, ctx.medecin2));
        assertEquals(ErreurMetier.Code.INTERDIT, e.getCode());
        assertFalse(ctx.affectation.etatBoxes().get(0).isLibre(), "le box reste occupé");
    }

    @Test
    void onNePeutPasCloturerUnPatientQuiAttend() throws SQLException {
        Passage p = arriveeTriee("DUPONT", NiveauTri.JAUNE);
        ErreurMetier e = assertThrows(ErreurMetier.class, () -> ctx.affectation.cloturerPassage(
                p.getId(), Ccmu.UN, Orientation.DOMICILE, ctx.medecin));
        assertEquals(ErreurMetier.Code.ETAT_INVALIDE, e.getCode());
    }

    /**
     * 6 appels simultanés pour 4 patients : chaque patient est appelé exactement une fois,
     * dans 4 boxes différents, et les 2 appels de trop reçoivent AUCUN_PATIENT.
     */
    @Test
    void desAppelsSimultanesNeDonnentJamaisLeMemePatient() throws Exception {
        for (int i = 0; i < 4; i++) {
            arriveeTriee("P" + i, NiveauTri.JAUNE);
        }
        ExecutorService pool = Executors.newFixedThreadPool(6);
        CountDownLatch depart = new CountDownLatch(1);
        List<Future<Affectation>> appels = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Medecin medecin = i % 2 == 0 ? ctx.medecin : ctx.medecin2;   // deux médecins en parallèle
            appels.add(pool.submit(() -> {
                depart.await();
                try {
                    return ctx.affectation.appelerPatientSuivant(medecin);
                } catch (ErreurMetier e) {
                    assertEquals(ErreurMetier.Code.AUCUN_PATIENT, e.getCode());
                    return null;
                }
            }));
        }
        depart.countDown();

        Set<Long> patients = new HashSet<>();
        Set<Long> boxes = new HashSet<>();
        int refus = 0;
        for (Future<Affectation> f : appels) {
            Affectation a = f.get();
            if (a == null) {
                refus++;
            } else {
                patients.add(a.passage().getId());
                boxes.add(a.box().getId());
            }
        }
        pool.shutdown();

        assertEquals(4, patients.size());
        assertEquals(4, boxes.size());
        assertEquals(2, refus);
        assertEquals(0, ctx.triage.tailleFile());
        long boxesOccupes = ctx.affectation.etatBoxes().stream().filter(b -> !b.isLibre()).count();
        assertEquals(4, boxesOccupes);
    }

    @Test
    void lEtatDesBoxesListeLesSixBoxes() throws SQLException {
        List<Box> boxes = ctx.affectation.etatBoxes();
        assertEquals(6, boxes.size());
        assertTrue(boxes.stream().allMatch(Box::isLibre));
    }

    @Test
    void chaqueMedecinAppelleLesPatientsDeSaFiliere() throws Exception {
        ctx.bdd.transaction(c -> {
            new com.urgences.dao.UtilisateurDao().definirFilieres(c, ctx.medecin.getId(),
                    java.util.EnumSet.of(com.urgences.modele.Filiere.MEDECINE));
            new com.urgences.dao.UtilisateurDao().definirFilieres(c, ctx.medecin2.getId(),
                    java.util.EnumSet.of(com.urgences.modele.Filiere.TRAUMATOLOGIE));
            return null;
        });
        Passage entorse = ctx.arrivee("ENTORSE");
        ctx.triage.trier(entorse.getId(), NiveauTri.JAUNE, ctx.ioa, com.urgences.modele.Constantes.AUCUNE, null,
                com.urgences.modele.Filiere.TRAUMATOLOGIE);
        ctx.horloge.avancer(5);
        Passage fievre = ctx.arrivee("FIEVRE");
        ctx.triage.trier(fievre.getId(), NiveauTri.VERT, ctx.ioa, com.urgences.modele.Constantes.AUCUNE, null,
                com.urgences.modele.Filiere.MEDECINE);

        // Le médecin de médecine reçoit la fièvre, même si l'entorse est plus urgente.
        assertEquals(fievre.getId(), ctx.affectation.appelerPatientSuivant(ctx.medecin).passage().getId());
        assertEquals(entorse.getId(), ctx.affectation.appelerPatientSuivant(ctx.medecin2).passage().getId());
    }

    @Test
    void unMedecinSansPatientDansSaFiliereVientEnRenfortEtCestNoteAuJournal() throws Exception {
        ctx.bdd.transaction(c -> {
            new com.urgences.dao.UtilisateurDao().definirFilieres(c, ctx.medecin.getId(),
                    java.util.EnumSet.of(com.urgences.modele.Filiere.PEDIATRIE));
            return null;
        });
        Passage p = ctx.arrivee("ADULTE");
        ctx.triage.trier(p.getId(), NiveauTri.VERT, ctx.ioa, com.urgences.modele.Constantes.AUCUNE, null,
                com.urgences.modele.Filiere.MEDECINE);
        assertEquals(p.getId(), ctx.affectation.appelerPatientSuivant(ctx.medecin).passage().getId());
        String details = ctx.bdd.lire(c -> {
            try (var st = c.createStatement();
                 var rs = st.executeQuery("SELECT details FROM journal WHERE action = 'PRISE_EN_CHARGE'")) {
                rs.next();
                return rs.getString(1);
            }
        });
        assertTrue(details.contains("renfort"), details);
    }

    @Test
    void unBoxReserveNAccueilleQueSaFiliereSaufUneUrgenceVitale() throws Exception {
        com.urgences.dao.BoxDao boxDao = new com.urgences.dao.BoxDao();
        ctx.bdd.transaction(c -> {
            for (Box b : boxDao.trouverTous(c)) {
                if (!b.getNom().equals("Box 6")) {
                    boxDao.reserver(c, b.getId(), com.urgences.modele.Filiere.PEDIATRIE);
                }
            }
            return null;
        });
        Passage adulte1 = ctx.arrivee("ADULTE1");
        ctx.triage.trier(adulte1.getId(), NiveauTri.JAUNE, ctx.ioa);
        Passage adulte2 = ctx.arrivee("ADULTE2");
        ctx.triage.trier(adulte2.getId(), NiveauTri.VERT, ctx.ioa);

        assertEquals("Box 6", ctx.affectation.appelerPatientSuivant(ctx.medecin).box().getNom(),
                "seul box partagé");
        ErreurMetier e = assertThrows(ErreurMetier.class, () -> ctx.affectation.appelerPatientSuivant(ctx.medecin2));
        assertEquals(ErreurMetier.Code.AUCUN_BOX, e.getCode());
        assertTrue(e.getMessage().contains("médecine"), e.getMessage());

        Passage vital = ctx.arrivee("VITAL");
        ctx.triage.trier(vital.getId(), NiveauTri.ROUGE, ctx.ioa);
        Affectation a = ctx.affectation.appelerPatientSuivant(ctx.medecin2);
        assertEquals(vital.getId(), a.passage().getId());
        assertEquals(com.urgences.modele.Filiere.PEDIATRIE, a.box().getFiliere(), "l'urgence vitale prend un box réservé");
    }
}
