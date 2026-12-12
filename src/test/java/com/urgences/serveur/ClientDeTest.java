package com.urgences.serveur;

import com.urgences.protocole.Protocole;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Client TCP minimal pour les tests : envoie des requêtes, attend les réponses
 * et met de côté les notifications EVT reçues entre-temps.
 */
class ClientDeTest implements AutoCloseable {

    private final Socket socket;
    private final Writer sortie;
    private final BlockingQueue<String> recues = new LinkedBlockingQueue<>();
    final List<List<String>> evenements = new CopyOnWriteArrayList<>();
    private long prochainNumero = 1;

    ClientDeTest(int port) throws IOException {
        socket = new Socket("localhost", port);
        sortie = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
        BufferedReader entree = new BufferedReader(
                new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        Thread lecteur = new Thread(() -> {
            try {
                String ligne;
                while ((ligne = entree.readLine()) != null) {
                    if (ligne.startsWith("EVT|")) {
                        evenements.add(Protocole.decouper(ligne));
                    } else {
                        recues.add(ligne);
                    }
                }
            } catch (IOException fin) {
                // socket fermée
            }
        });
        lecteur.setDaemon(true);
        lecteur.start();
    }

    /** Envoie une ligne brute et renvoie la première ligne de réponse, découpée. */
    List<String> brut(String ligne) throws Exception {
        sortie.write(ligne + "\n");
        sortie.flush();
        return Protocole.decouper(lire());
    }

    /** Envoie une requête et renvoie sa réponse (première ligne), découpée en champs. */
    List<String> requete(String commande, Object... arguments) throws Exception {
        long numero = prochainNumero++;
        Object[] champs = new Object[3 + arguments.length];
        champs[0] = "REQ";
        champs[1] = numero;
        champs[2] = commande;
        System.arraycopy(arguments, 0, champs, 3, arguments.length);
        List<String> reponse = brut(Protocole.joindre(champs));
        if (!reponse.get(1).equals(String.valueOf(numero))) {
            throw new AssertionError("Réponse à une autre requête : " + reponse);
        }
        return reponse;
    }

    /** Requête à réponse en liste : renvoie les lignes LIGNE (sans « LIGNE » ni le numéro). */
    List<List<String>> liste(String commande, Object... arguments) throws Exception {
        List<String> entete = requete(commande, arguments);
        if (!entete.get(0).equals("OK")) {
            throw new AssertionError("Échec de " + commande + " : " + entete);
        }
        int n = Integer.parseInt(entete.get(2));
        List<List<String>> lignes = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            List<String> l = Protocole.decouper(lire());
            lignes.add(l.subList(2, l.size()));
        }
        return lignes;
    }

    /** Attend qu'au moins {@code n} événements soient arrivés (au plus 5 s). */
    void attendreEvenements(int n) throws InterruptedException {
        long limite = System.currentTimeMillis() + 5000;
        while (evenements.size() < n && System.currentTimeMillis() < limite) {
            Thread.sleep(10);
        }
    }

    private String lire() throws InterruptedException {
        String l = recues.poll(5, TimeUnit.SECONDS);
        if (l == null) {
            throw new AssertionError("Pas de réponse du serveur");
        }
        return l;
    }

    boolean estFermeParLeServeur() throws InterruptedException {
        Thread.sleep(100);
        try {
            return socket.getInputStream().read() == -1;
        } catch (IOException e) {
            return true;
        }
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
