package com.urgences.client;

import javafx.scene.Parent;

/** Un écran de l'application. */
public interface Ecran {

    Parent racine();

    /** Appelé quand on quitte l'écran : arrêter les minuteries, retirer les écouteurs. */
    default void fermer() { }
}
