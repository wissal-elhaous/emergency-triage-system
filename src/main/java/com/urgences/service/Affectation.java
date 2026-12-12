package com.urgences.service;

import com.urgences.modele.Box;
import com.urgences.modele.Passage;

/** Résultat de l'appel du patient suivant : le patient et le box où l'installer. */
public record Affectation(Passage passage, Box box) {
}
