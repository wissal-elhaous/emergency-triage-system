package com.urgences.serveur;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * Serveur TCP multi-clients.
 *
 * <p>Un thread « d'accueil » attend les connexions ({@code accept}). Chaque client accepté
 * est confié à un {@link GestionnaireClient}, exécuté par un pool de threads de taille fixe :
 * le nombre de threads reste borné même si beaucoup de clients se connectent.</p>
 */
public class ServeurUrgences {

    private static final Logger LOG = Logger.getLogger(ServeurUrgences.class.getName());
    public static final int MAX_CLIENTS = 50;

    private final int portDemande;
    private final Services services;
    private final ExecutorService pool = Executors.newFixedThreadPool(MAX_CLIENTS);
    private final Set<Socket> clients = ConcurrentHashMap.newKeySet();
    private ServerSocket serveur;
    private Thread accueil;

    /** @param port port d'écoute ; 0 = un port libre choisi par le système (utile pour les tests) */
    public ServeurUrgences(int port, Services services) {
        this.portDemande = port;
        this.services = services;
    }

    public synchronized void demarrer() throws IOException {
        if (serveur != null) {
            throw new IllegalStateException("Serveur déjà démarré");
        }
        serveur = new ServerSocket(portDemande);
        accueil = new Thread(this::accepterLesClients, "accueil-clients");
        accueil.start();
        LOG.info("Serveur des urgences à l'écoute sur le port " + getPort());
    }

    private void accepterLesClients() {
        while (!serveur.isClosed()) {
            try {
                Socket socket = serveur.accept();
                clients.add(socket);
                pool.execute(new GestionnaireClient(socket, services, () -> clients.remove(socket)));
            } catch (SocketException e) {
                return;                              // serveur arrêté
            } catch (IOException e) {
                LOG.warning("Échec d'une connexion entrante : " + e.getMessage());
            }
        }
    }

    public int getPort() {
        return serveur.getLocalPort();
    }

    public int nombreClients() {
        return clients.size();
    }

    /** Ferme l'écoute, déconnecte tous les clients et arrête les threads. */
    public synchronized void arreter() throws IOException, InterruptedException {
        if (serveur == null) {
            return;
        }
        serveur.close();
        for (Socket s : clients) {
            s.close();
        }
        pool.shutdown();
        if (!pool.awaitTermination(5, TimeUnit.SECONDS)) {
            pool.shutdownNow();
        }
        accueil.join();
        LOG.info("Serveur arrêté");
    }
}
