package com.urgences.evenement;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.urgences.Fabrique.T0;
import static org.junit.jupiter.api.Assertions.*;

class DiffuseurEvenementsTest {

    private final Evenement evenement = new Evenement(TypeEvenement.TRIAGE, 42, T0);

    @Test
    void tousLesObservateursSontPrevenus() {
        DiffuseurEvenements diffuseur = new DiffuseurEvenements();
        List<String> recus = new ArrayList<>();
        diffuseur.abonner(e -> recus.add("A:" + e.passageId()));
        diffuseur.abonner(e -> recus.add("B:" + e.passageId()));
        diffuseur.publier(evenement);
        assertEquals(List.of("A:42", "B:42"), recus);
    }

    @Test
    void unObservateurDesabonneNEstPlusPrevenu() {
        DiffuseurEvenements diffuseur = new DiffuseurEvenements();
        List<Evenement> recus = new ArrayList<>();
        ObservateurUrgences o = recus::add;
        diffuseur.abonner(o);
        diffuseur.desabonner(o);
        diffuseur.publier(evenement);
        assertTrue(recus.isEmpty());
        assertEquals(0, diffuseur.nombreObservateurs());
    }

    @Test
    void unObservateurEnPanneNEmpechePasLesAutres() {
        DiffuseurEvenements diffuseur = new DiffuseurEvenements();
        List<Evenement> recus = new ArrayList<>();
        diffuseur.abonner(e -> { throw new IllegalStateException("client déconnecté"); });
        diffuseur.abonner(recus::add);
        diffuseur.publier(evenement);
        assertEquals(1, recus.size());
    }

    @Test
    void unObservateurPeutSeDesabonnerPendantUneDiffusion() {
        DiffuseurEvenements diffuseur = new DiffuseurEvenements();
        ObservateurUrgences[] moi = new ObservateurUrgences[1];
        moi[0] = e -> diffuseur.desabonner(moi[0]);
        diffuseur.abonner(moi[0]);
        diffuseur.publier(evenement);            // pas de ConcurrentModificationException
        assertEquals(0, diffuseur.nombreObservateurs());
    }
}
