package com.urgences.client;

/**
 * Point d'entrée pour lancer le client depuis l'IDE.
 *
 * <p>Quand JavaFX est sur le classpath (et non le module-path), Java refuse de démarrer
 * une classe qui hérite directement d'{@code Application} (« JavaFX runtime components
 * are missing »). Passer par cette classe intermédiaire contourne le problème.</p>
 */
public final class Lanceur {

    private Lanceur() { }

    public static void main(String[] args) {
        ClientApp.main(args);
    }
}
