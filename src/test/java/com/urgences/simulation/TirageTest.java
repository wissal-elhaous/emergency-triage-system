package com.urgences.simulation;

import com.urgences.modele.NiveauTri;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TirageTest {

    private static final int N = 200_000;

    @Test
    void lesProportionsDesNiveauxSontRespectees() {
        Tirage t = new Tirage(new Random(1));
        int[] compte = new int[5];
        for (int i = 0; i < N; i++) {
            compte[t.niveau().ordinal()]++;
        }
        for (int i = 0; i < 5; i++) {
            assertEquals(Tirage.PROPORTIONS[i], (double) compte[i] / N, 0.005,
                    "niveau " + NiveauTri.values()[i]);
        }
    }

    @Test
    void laLoiExponentielleALaBonneMoyenne() {
        Tirage t = new Tirage(new Random(2));
        double somme = 0;
        for (int i = 0; i < N; i++) {
            double x = t.exponentielle(300);
            assertTrue(x >= 0);
            somme += x;
        }
        assertEquals(300, somme / N, 300 * 0.02);
    }

    @Test
    void uneMemeGraineRejoueLaMemeSimulation() {
        Tirage a = new Tirage(new Random(7));
        Tirage b = new Tirage(new Random(7));
        for (int i = 0; i < 100; i++) {
            assertEquals(a.niveau(), b.niveau());
            assertEquals(a.exponentielle(10), b.exponentielle(10), 0);
        }
    }

    @Test
    void lesProportionsFontCent() {
        double somme = 0;
        for (double p : Tirage.PROPORTIONS) {
            somme += p;
        }
        assertEquals(1.0, somme, 1e-9);
    }
}
