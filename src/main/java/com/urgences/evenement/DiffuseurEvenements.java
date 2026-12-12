package com.urgences.evenement;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Sujet du pattern Observer : diffuse chaque événement à tous les observateurs abonnés.
 *
 * <p>La liste est une {@link CopyOnWriteArrayList} : des clients peuvent s'abonner ou se
 * désabonner (connexion, déconnexion) pendant qu'un autre thread diffuse un événement,
 * sans {@code ConcurrentModificationException} et sans verrou. Ce choix convient car
 * les diffusions sont bien plus fréquentes que les abonnements.</p>
 */
public class DiffuseurEvenements {

    private static final Logger LOG = Logger.getLogger(DiffuseurEvenements.class.getName());

    private final List<ObservateurUrgences> observateurs = new CopyOnWriteArrayList<>();

    public void abonner(ObservateurUrgences o) {
        observateurs.add(o);
    }

    public void desabonner(ObservateurUrgences o) {
        observateurs.remove(o);
    }

    public int nombreObservateurs() {
        return observateurs.size();
    }

    /**
     * Prévient chaque observateur. Si l'un d'eux échoue (client déconnecté, par exemple),
     * l'erreur est journalisée et les autres sont quand même prévenus.
     */
    public void publier(Evenement e) {
        for (ObservateurUrgences o : observateurs) {
            try {
                o.surEvenement(e);
            } catch (RuntimeException ex) {
                LOG.log(Level.WARNING, "Observateur en échec sur " + e, ex);
            }
        }
    }
}
