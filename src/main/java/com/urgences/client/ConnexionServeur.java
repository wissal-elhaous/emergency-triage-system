package com.urgences.client;

import com.urgences.protocole.Protocole;
import com.urgences.protocole.Requete;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Côté client du protocole. Indépendant de JavaFX : il peut être testé sans interface.
 *
 * <p>Un thread « lecteur » lit en permanence ce que le serveur envoie :</p>
 * <ul>
 *   <li>une réponse {@code OK}/{@code ERR} termine la requête de même numéro
 *       (chaque requête renvoie un {@link CompletableFuture}) ;</li>
 *   <li>une notification {@code EVT} est transmise aux écouteurs.</li>
 * </ul>
 * <p>L'interface n'est donc jamais bloquée en attendant le réseau.</p>
 */
public final class ConnexionServeur implements AutoCloseable {

    /** Notification poussée par le serveur. */
    public record Notification(String type, long passageId, String date) { }

    private record Attente(boolean liste, CompletableFuture<List<List<String>>> resultat) { }

    private static final int DELAI_REPONSE_S = 10;

    private final Socket socket = new Socket();
    private final Writer sortie;
    private final BufferedReader entree;
    private final AtomicLong numeros = new AtomicLong();
    private final Map<Long, Attente> enAttente = new ConcurrentHashMap<>();
    private final List<Consumer<Notification>> ecouteurs = new CopyOnWriteArrayList<>();
    private final List<Runnable> surPerte = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService ping;
    private volatile boolean fermeeVolontairement;

    public ConnexionServeur(String hote, int port) throws IOException {
        socket.setTcpNoDelay(true);      // messages courts et interactifs : pas d'algorithme de Nagle
        socket.connect(new InetSocketAddress(hote, port), 5000);
        sortie = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
        entree = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));

        Thread lecteur = new Thread(this::lire, "lecteur-serveur");
        lecteur.setDaemon(true);
        lecteur.start();

        // Un PING toutes les 5 minutes évite la déconnexion pour inactivité (30 min côté serveur).
        ping = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ping");
            t.setDaemon(true);
            return t;
        });
        ping.scheduleAtFixedRate(() -> requete("PING"), 5, 5, TimeUnit.MINUTES);
    }

    // ------------------------------------------------------------------
    // Envoi
    // ------------------------------------------------------------------

    /** Requête à réponse simple : renvoie les données qui suivent {@code OK|num}. */
    public CompletableFuture<List<String>> requete(String commande, Object... arguments) {
        return envoyer(false, commande, arguments).thenApply(l -> l.get(0));
    }

    /** Requête à réponse en liste : renvoie les lignes, sans {@code LIGNE|num}. */
    public CompletableFuture<List<List<String>>> liste(String commande, Object... arguments) {
        return envoyer(true, commande, arguments).thenApply(l -> l.subList(1, l.size()));
    }

    private CompletableFuture<List<List<String>>> envoyer(boolean liste, String commande, Object... arguments) {
        long numero = numeros.incrementAndGet();
        CompletableFuture<List<List<String>>> resultat = new CompletableFuture<>();
        enAttente.put(numero, new Attente(liste, resultat));

        List<String> args = new ArrayList<>();
        for (Object a : arguments) {
            args.add(a == null ? "" : a.toString());
        }
        String ligne = new Requete(numero, commande, args).encoder();
        try {
            synchronized (sortie) {
                sortie.write(ligne);
                sortie.write('\n');
                sortie.flush();
            }
        } catch (IOException e) {
            enAttente.remove(numero);
            resultat.completeExceptionally(e);
        }
        return resultat.orTimeout(DELAI_REPONSE_S, TimeUnit.SECONDS);
    }

    // ------------------------------------------------------------------
    // Réception (thread lecteur)
    // ------------------------------------------------------------------

    private void lire() {
        try {
            String ligne;
            while ((ligne = entree.readLine()) != null) {
                List<String> champs = Protocole.decouper(ligne);
                switch (champs.get(0)) {
                    case "EVT" -> diffuser(champs);
                    case "OK"  -> repondre(champs);
                    case "ERR" -> refuser(champs);
                    default    -> { /* ligne inattendue : ignorée */ }
                }
            }
        } catch (IOException | RuntimeException e) {
            // connexion coupée ou ligne illisible : traité ci-dessous
        }
        IOException perte = new IOException("Connexion au serveur perdue");
        enAttente.values().forEach(a -> a.resultat().completeExceptionally(perte));
        enAttente.clear();
        ping.shutdownNow();
        if (!fermeeVolontairement) {
            surPerte.forEach(Runnable::run);
        }
    }

    private void repondre(List<String> champs) throws IOException {
        Attente a = enAttente.remove(Long.parseLong(champs.get(1)));
        List<List<String>> resultat = new ArrayList<>();
        resultat.add(champs.subList(2, champs.size()));
        if (a != null && a.liste()) {
            int n = Integer.parseInt(champs.get(2));
            for (int i = 0; i < n; i++) {
                List<String> l = Protocole.decouper(entree.readLine());
                resultat.add(l.subList(2, l.size()));
            }
        }
        if (a != null) {
            a.resultat().complete(resultat);
        }
    }

    private void refuser(List<String> champs) {
        Attente a = enAttente.remove(Long.parseLong(champs.get(1)));
        if (a != null) {
            a.resultat().completeExceptionally(new ErreurServeur(champs.get(2), champs.size() > 3 ? champs.get(3) : ""));
        }
    }

    private void diffuser(List<String> champs) {
        Notification n = new Notification(champs.get(1), Long.parseLong(champs.get(2)), champs.get(3));
        for (Consumer<Notification> e : ecouteurs) {
            e.accept(n);
        }
    }

    // ------------------------------------------------------------------

    /** L'écouteur est appelé dans le thread lecteur (et non le thread JavaFX). */
    public void ajouterEcouteur(Consumer<Notification> e) {
        ecouteurs.add(e);
    }

    public void retirerEcouteur(Consumer<Notification> e) {
        ecouteurs.remove(e);
    }

    /** Appelé si la connexion est coupée par le serveur ou le réseau. */
    public void surPerteDeConnexion(Runnable action) {
        surPerte.add(action);
    }

    @Override
    public void close() {
        fermeeVolontairement = true;
        ping.shutdownNow();
        try {
            socket.close();
        } catch (IOException ignoree) {
            // déjà fermée
        }
    }
}
