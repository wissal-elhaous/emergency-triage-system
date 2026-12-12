package com.urgences.client;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.evenement.DiffuseurEvenements;
import com.urgences.modele.Administrateur;
import com.urgences.modele.Role;
import com.urgences.serveur.ServeurUrgences;
import com.urgences.serveur.Services;
import com.urgences.service.ServiceAffectation;
import com.urgences.service.ServiceAuthentification;
import com.urgences.service.ServiceDossier;
import com.urgences.service.ServiceJournal;
import com.urgences.service.ServiceStatistiques;
import com.urgences.service.ServiceTriage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static com.urgences.Fabrique.nouvelleBase;
import static org.junit.jupiter.api.Assertions.*;

/** Le client réseau (sans interface) face à un vrai serveur. */
class ConnexionServeurTest {

    @TempDir
    Path dossier;

    private ServeurUrgences serveur;

    @BeforeEach
    void demarrer() throws Exception {
        BaseDeDonnees bdd = nouvelleBase(dossier);
        Clock horloge = Clock.systemDefaultZone();
        DiffuseurEvenements diffuseur = new DiffuseurEvenements();
        ServiceTriage triage = new ServiceTriage(bdd, diffuseur, horloge);
        ServiceAuthentification auth = new ServiceAuthentification(bdd, 1_000);
        auth.creerAdminSiAbsent("Admin2026!".toCharArray());
        Administrateur admin = (Administrateur) auth.connecter("admin", "Admin2026!".toCharArray());
        auth.creerUtilisateur(admin, "ioa", "Infirmiere1".toCharArray(), Role.INFIRMIER, "MARTIN", "Sophie");
        serveur = new ServeurUrgences(0, new Services(triage, new ServiceAffectation(bdd, triage, diffuseur, horloge),
                auth, new ServiceStatistiques(bdd), new ServiceJournal(bdd), diffuseur, new ServiceDossier(bdd, horloge)));
        serveur.demarrer();
    }

    @AfterEach
    void arreter() throws Exception {
        serveur.arreter();
    }

    private static <T> T attendre(CompletableFuture<T> f) throws Exception {
        return f.get(5, TimeUnit.SECONDS);
    }

    @Test
    void requetesListesEtNotifications() throws Exception {
        try (ConnexionServeur c = new ConnexionServeur("localhost", serveur.getPort())) {
            List<ConnexionServeur.Notification> notifications = new CopyOnWriteArrayList<>();
            c.ajouterEcouteur(notifications::add);

            assertEquals(List.of("INFIRMIER", "MARTIN", "Sophie"),
                    attendre(c.requete("CONNEXION", "ioa", "Infirmiere1")).subList(1, 4));
            String id = attendre(c.requete("ARRIVEE", "Dupont", "Marie", "", "F", "chute | poignet")).get(0);
            attendre(c.requete("TRIER", id, 3));

            // Plusieurs requêtes envoyées sans attendre : chaque réponse retrouve sa requête
            CompletableFuture<List<List<String>>> file = c.liste("FILE");
            CompletableFuture<List<List<String>>> boxes = c.liste("BOXES");
            CompletableFuture<List<String>> ping = c.requete("PING");
            assertEquals("chute | poignet", attendre(file).get(0).get(6));
            assertEquals(6, attendre(boxes).size());
            assertTrue(attendre(ping).isEmpty());

            Thread.sleep(200);
            assertEquals(List.of("ARRIVEE", "TRIAGE"), notifications.stream().map(ConnexionServeur.Notification::type).toList());
        }
    }

    @Test
    void unRefusDuServeurDevientUneErreurServeur() throws Exception {
        try (ConnexionServeur c = new ConnexionServeur("localhost", serveur.getPort())) {
            ExecutionException e = assertThrows(ExecutionException.class,
                    () -> attendre(c.requete("CONNEXION", "ioa", "faux")));
            assertTrue(e.getCause() instanceof ErreurServeur);
            assertEquals("IDENTIFIANTS_INVALIDES", ((ErreurServeur) e.getCause()).getCode());
        }
    }

    @Test
    void laPerteDuServeurEstSignalee() throws Exception {
        ConnexionServeur c = new ConnexionServeur("localhost", serveur.getPort());
        CompletableFuture<Boolean> perdue = new CompletableFuture<>();
        c.surPerteDeConnexion(() -> perdue.complete(true));
        attendre(c.requete("CONNEXION", "ioa", "Infirmiere1"));
        serveur.arreter();
        assertTrue(perdue.get(5, TimeUnit.SECONDS));
        c.close();
    }
}
