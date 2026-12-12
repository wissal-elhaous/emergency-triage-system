package com.urgences.evenement;

/** Pattern Observer : tout composant qui veut être prévenu des changements. */
@FunctionalInterface
public interface ObservateurUrgences {
    void surEvenement(Evenement e);
}
