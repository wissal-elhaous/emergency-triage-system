package com.urgences.simulation;

import com.urgences.client.ConnexionServeur;
import com.urgences.client.ErreurServeur;
import com.urgences.modele.NiveauTri;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

/**
 * Simulation de charge : de vrais clients réseau jouent les soignants.
 *
 * <ul>
 *   <li>un thread « accueil » enregistre et trie des patients qui arrivent selon un
 *       processus de Poisson (délais exponentiels entre deux arrivées) ;</li>
 *   <li>un thread par médecin appelle le patient suivant, le « soigne » pendant une durée
 *       aléatoire, puis clôture son passage.</li>
 * </ul>
 *
 * <p>{@code acceleration} comprime le temps simulé : à 60, une heure simulée dure une minute.
 * Le serveur, lui, garde l'heure réelle : les attentes et retards qu'il calcule restent en temps
 * réel. Une simulation accélérée sert donc à tester la charge et la concurrence, pas à
 * mesurer des temps d'attente réalistes (pour cela : acceleration = 1).</p>
 */
public class Simulation {

    private static final Logger LOG = Logger.getLogger(Simulation.class.getName());

    /** Identifiant et mot de passe d'un compte. */
    public record Compte(String login, String motDePasse) { }

    private final String hote;
    private final int port;
    private final Compte infirmier;
    private final List<Compte> medecins;
    private final double arriveesParHeure;
    private final double acceleration;
    private final Tirage tirage;

    private volatile boolean enCours;
    private final AtomicInteger arrivees = new AtomicInteger();
    private final AtomicInteger prises = new AtomicInteger();
    private final AtomicInteger sorties = new AtomicInteger();
    private final AtomicInteger attentesBox = new AtomicInteger();
    private final AtomicInteger erreurs = new AtomicInteger();
    private final AtomicInteger fileMax = new AtomicInteger();
    private final ConcurrentLinkedQueue<Long> latences = new ConcurrentLinkedQueue<>();

    public Simulation(String hote, int port, Compte infirmier, List<Compte> medecins,
                      double arriveesParHeure, double acceleration, long graine) {
        this.hote = hote;
        this.port = port;
        this.infirmier = infirmier;
        this.medecins = List.copyOf(medecins);
        this.arriveesParHeure = arriveesParHeure;
        this.acceleration = acceleration;
        this.tirage = new Tirage(new Random(graine));
    }

    /** Lance la simulation pendant la durée donnée (temps réel), puis renvoie le bilan. */
    public Rapport executer(long dureeSecondes) throws Exception {
        enCours = true;
        long debut = System.nanoTime();
        List<Thread> threads = new ArrayList<>();
        List<ConnexionServeur> connexions = new ArrayList<>();
        try {
            ConnexionServeur accueil = connecter(infirmier);
            connexions.add(accueil);
            threads.add(demarrer("sim-accueil", () -> boucleAccueil(accueil)));
            for (Compte m : medecins) {
                ConnexionServeur c = connecter(m);
                connexions.add(c);
                Tirage propre;
                synchronized (tirage) {
                    propre = new Tirage(new Random(Double.doubleToLongBits(tirage.exponentielle(1))));
                }
                threads.add(demarrer("sim-" + m.login(), () -> boucleMedecin(c, propre)));
            }

            TimeUnit.SECONDS.sleep(dureeSecondes);
        } finally {
            enCours = false;
            for (Thread t : threads) {
                t.join(10_000);
            }
            connexions.forEach(ConnexionServeur::close);
        }
        return rapport((System.nanoTime() - debut) / 1e9);
    }

    // ------------------------------------------------------------------

    private void boucleAccueil(ConnexionServeur c) {
        double moyenneSecondes = 3600.0 / arriveesParHeure;
        while (enCours) {
            dormir(tirage.exponentielle(moyenneSecondes));
            if (!enCours) {
                return;
            }
            try {
                NiveauTri niveau = tirage.niveau();
                String id = appeler(c.requete("ARRIVEE", tirage.nom(), tirage.prenom(), "",
                        tirage.sexe(), tirage.motif(niveau))).get(0);
                appeler(c.requete("TRIER", id, niveau.getNiveau()));
                arrivees.incrementAndGet();
                int taille = appeler(c.liste("FILE")).size();
                fileMax.accumulateAndGet(taille, Math::max);
            } catch (Exception e) {
                erreur(e);
            }
        }
    }

    private void boucleMedecin(ConnexionServeur c, Tirage t) {
        while (enCours) {
            try {
                List<String> r = appeler(c.requete("APPELER_SUIVANT"));
                prises.incrementAndGet();
                NiveauTri niveau = NiveauTri.depuisNiveau(Integer.parseInt(r.get(5)));
                dormir(t.dureeConsultation(niveau) * 60);
                appeler(c.requete("CLOTURER", r.get(0), t.ccmu(niveau).getCode(), t.orientation(niveau)));
                sorties.incrementAndGet();
            } catch (ExecutionException e) {
                if (e.getCause() instanceof ErreurServeur es
                        && (es.getCode().equals("AUCUN_PATIENT") || es.getCode().equals("AUCUN_BOX"))) {
                    if (es.getCode().equals("AUCUN_BOX")) {
                        attentesBox.incrementAndGet();
                    }
                    dormir(60);                 // on réessaie une minute (simulée) plus tard
                } else {
                    erreur(e);
                }
            } catch (Exception e) {
                erreur(e);
            }
        }
    }

    // ------------------------------------------------------------------

    private ConnexionServeur connecter(Compte compte) throws Exception {
        ConnexionServeur c = new ConnexionServeur(hote, port);
        appeler(c.requete("CONNEXION", compte.login(), compte.motDePasse()));
        return c;
    }

    /** Attend la réponse et mesure le temps de réponse. */
    private <T> T appeler(CompletableFuture<T> appel) throws Exception {
        long t0 = System.nanoTime();
        T r = appel.get(15, TimeUnit.SECONDS);
        latences.add(System.nanoTime() - t0);
        return r;
    }

    /** Attend une durée exprimée en secondes SIMULÉES. */
    private void dormir(double secondesSimulees) {
        long ms = (long) (secondesSimulees * 1000 / acceleration);
        long fin = System.currentTimeMillis() + ms;
        try {
            while (enCours && System.currentTimeMillis() < fin) {
                Thread.sleep(Math.min(50, Math.max(1, fin - System.currentTimeMillis())));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void erreur(Exception e) {
        erreurs.incrementAndGet();
        LOG.warning("Erreur pendant la simulation : " + e);
    }

    private static Thread demarrer(String nom, Runnable r) {
        Thread t = new Thread(r, nom);
        t.start();
        return t;
    }

    private Rapport rapport(double duree) {
        List<Long> l = new ArrayList<>(latences);
        Collections.sort(l);
        return new Rapport(arrivees.get(), prises.get(), sorties.get(), attentesBox.get(), erreurs.get(),
                l.size(), centile(l, 0.50), centile(l, 0.95), l.isEmpty() ? 0 : l.get(l.size() - 1) / 1e6,
                fileMax.get(), duree);
    }

    private static double centile(List<Long> tries, double p) {
        if (tries.isEmpty()) {
            return 0;
        }
        int i = (int) Math.ceil(p * tries.size()) - 1;
        return tries.get(Math.max(0, i)) / 1e6;
    }
}
