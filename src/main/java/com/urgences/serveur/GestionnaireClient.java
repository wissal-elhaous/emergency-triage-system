package com.urgences.serveur;

import com.urgences.evenement.Evenement;
import com.urgences.evenement.ObservateurUrgences;
import com.urgences.protocole.Protocole;
import com.urgences.protocole.Requete;
import com.urgences.service.ErreurMetier;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.logging.Logger;

import static com.urgences.dao.ConversionSql.texte;

/**
 * Dialogue avec UN client TCP (client JavaFX), dans son propre thread.
 * L'exécution des commandes est déléguée à {@link ProcesseurCommandes}, partagé avec la passerelle web.
 *
 * <p>Le gestionnaire est aussi un observateur : une fois le client connecté, il reçoit
 * les événements et les pousse au client sous forme de lignes {@code EVT|...}.</p>
 *
 * <p><b>Écritures atomiques.</b> Deux threads écrivent sur la même socket : celui du client
 * (réponses) et celui qui publie un événement (notifications). Toutes les écritures passent
 * par {@link #envoyer}, sous un verrou : une réponse en plusieurs lignes n'est jamais
 * coupée par un {@code EVT}.</p>
 */
public final class GestionnaireClient implements Runnable, ObservateurUrgences {

    private static final Logger LOG = Logger.getLogger(GestionnaireClient.class.getName());
    static final int DELAI_INACTIVITE_MS = 30 * 60 * 1000;

    private final Socket socket;
    private final ProcesseurCommandes processeur;
    private final Runnable aLaFermeture;
    private final Object verrouEcriture = new Object();
    private Writer sortie;

    public GestionnaireClient(Socket socket, Services services, Runnable aLaFermeture) {
        this.socket = socket;
        this.processeur = new ProcesseurCommandes(services, this);
        this.aLaFermeture = aLaFermeture;
    }

    @Override
    public void run() {
        try (socket;
             BufferedReader entree = new BufferedReader(
                     new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {
            socket.setSoTimeout(DELAI_INACTIVITE_MS);
            // Désactive l'algorithme de Nagle : sans cela, une notification envoyée juste après
            // une réponse attend l'accusé de réception du client (jusqu'à ~40 ms de retard).
            socket.setTcpNoDelay(true);
            sortie = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            String ligne;
            while ((ligne = entree.readLine()) != null) {
                if (ligne.isBlank()) {
                    continue;
                }
                envoyer(traiter(ligne));
                if (processeur.deconnexionDemandee()) {
                    break;
                }
            }
        } catch (SocketTimeoutException e) {
            LOG.info("Client inactif déconnecté : " + socket.getRemoteSocketAddress());
        } catch (IOException e) {
            LOG.fine("Connexion interrompue : " + socket.getRemoteSocketAddress());
        } finally {
            fermer();
        }
    }

    /** Transforme une ligne reçue en lignes de réponse. */
    List<String> traiter(String ligne) {
        Requete r;
        try {
            r = Requete.decoder(ligne);
        } catch (IllegalArgumentException e) {
            return List.of(Protocole.joindre("ERR", 0, ErreurMetier.Code.REQUETE_INVALIDE, e.getMessage()));
        }
        return processeur.traiter(r).enLignes(r.numero());
    }

    @Override
    public void surEvenement(Evenement e) {
        envoyer(List.of(Protocole.joindre("EVT", e.type(), e.passageId(), texte(e.date()))));
    }

    /** Envoie un bloc de lignes d'un seul tenant. */
    void envoyer(List<String> lignes) {
        synchronized (verrouEcriture) {
            if (sortie == null || socket.isClosed()) {
                return;
            }
            try {
                for (String l : lignes) {
                    sortie.write(l);
                    sortie.write('\n');
                }
                sortie.flush();
            } catch (IOException e) {
                fermer();                 // client parti : on arrête de lui écrire
            }
        }
    }

    private void fermer() {
        processeur.fermer();
        try {
            socket.close();
        } catch (IOException ignoree) {
            // déjà fermée
        }
        aLaFermeture.run();
    }
}
