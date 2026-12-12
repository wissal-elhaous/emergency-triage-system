package com.urgences.service;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.dao.EvaluationTriDao;
import com.urgences.dao.JournalDao;
import com.urgences.dao.PassageDao;
import com.urgences.dao.PatientDao;
import com.urgences.evenement.DiffuseurEvenements;
import com.urgences.evenement.Evenement;
import com.urgences.evenement.TypeEvenement;
import com.urgences.modele.Constantes;
import com.urgences.modele.EvaluationTri;
import com.urgences.modele.Infirmier;
import com.urgences.modele.ModeArrivee;
import com.urgences.modele.Filiere;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Passage;
import com.urgences.modele.Patient;
import com.urgences.modele.PeutEnregistrerArrivee;
import com.urgences.modele.StatutPassage;
import com.urgences.triage.FileTriage;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import static com.urgences.service.ErreurMetier.Code.*;

/**
 * Accueil et triage des patients.
 *
 * <p><b>Concurrence.</b> La file de triage est partagée par tous les clients connectés.
 * Elle est protégée par un {@link ReentrantReadWriteLock} :</p>
 * <ul>
 *   <li>lecture partagée : plusieurs tableaux de bord affichent la file en même temps ;</li>
 *   <li>écriture exclusive : un tri, un re-tri ou un appel de patient à la fois.</li>
 * </ul>
 *
 * <p><b>Cohérence base / mémoire.</b> La base est modifiée d'abord, dans une transaction.
 * La file en mémoire n'est mise à jour qu'APRÈS la validation (commit) : si la transaction
 * échoue, la file reste inchangée. Le verrou d'écriture est gardé pendant les deux étapes,
 * pour qu'aucun autre thread ne voie un état intermédiaire.</p>
 *
 * <p><b>Rôles.</b> Les méthodes demandent un {@link Infirmier} et non un simple utilisateur :
 * c'est le compilateur qui garantit qu'un médecin ne peut pas trier.</p>
 */
public class ServiceTriage {

    private final BaseDeDonnees bdd;
    private final DiffuseurEvenements diffuseur;
    private final Clock horloge;

    private final FileTriage file = new FileTriage();
    private final ReentrantReadWriteLock verrou = new ReentrantReadWriteLock(true);   // équitable

    private final PatientDao patientDao = new PatientDao();
    private final PassageDao passageDao = new PassageDao();
    private final EvaluationTriDao evaluationDao = new EvaluationTriDao();
    private final JournalDao journalDao = new JournalDao();

    public ServiceTriage(BaseDeDonnees bdd, DiffuseurEvenements diffuseur, Clock horloge) {
        this.bdd = bdd;
        this.diffuseur = diffuseur;
        this.horloge = horloge;
    }

    /** Reconstruit la file depuis la base (au démarrage du serveur). */
    public void recharger() throws SQLException {
        List<Passage> enAttente = bdd.lire(c -> passageDao.trouverParStatut(c, StatutPassage.EN_ATTENTE));
        verrou.writeLock().lock();
        try {
            file.vider();
            for (Passage p : enAttente) {
                file.ajouter(p);
            }
        } finally {
            verrou.writeLock().unlock();
        }
    }

    /** Arrivée enregistrée par l'infirmier, sans précision sur le mode d'arrivée. */
    public Passage enregistrerArrivee(Patient patient, String motif, Infirmier auteur) throws SQLException {
        return enregistrerArrivee(patient, motif, null, auteur);
    }

    /**
     * Enregistre l'arrivée d'un patient (agent d'accueil, ou infirmier en urgence).
     * Un nouveau patient (id = 0) est créé ; pour un patient déjà connu, seule la partie
     * administrative de sa fiche est mise à jour, jamais son dossier médical.
     * Le passage attend ensuite le tri : il n'entre pas encore dans la file.
     *
     * @throws ErreurMetier ETAT_INVALIDE si ce patient est déjà présent aux urgences
     */
    public Passage enregistrerArrivee(Patient patient, String motif, ModeArrivee mode,
                                      PeutEnregistrerArrivee auteur) throws SQLException {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Passage passage = bdd.transaction(c -> {
            if (patient.getId() == 0) {
                patientDao.inserer(c, patient);
            } else {
                if (patientDao.trouverParId(c, patient.getId()).isEmpty()) {
                    throw new ErreurMetier(INTROUVABLE, "Patient " + patient.getId() + " introuvable");
                }
                boolean dejaPresent = passageDao.trouverParPatient(c, patient.getId()).stream()
                        .anyMatch(p -> p.getStatut() != StatutPassage.TERMINE);
                if (dejaPresent) {
                    throw new ErreurMetier(ETAT_INVALIDE, patient.getNom() + " " + patient.getPrenom()
                            + " est déjà enregistré(e) aux urgences");
                }
                patientDao.mettreAJourAdministratif(c, patient);
            }
            Passage p = new Passage(0, patient, motif, maintenant);
            p.renseignerAccueil(mode, auteur.getId());
            passageDao.inserer(c, p);
            journalDao.ecrire(c, auteur.getId(), "ARRIVEE",
                    "passage " + p.getId() + " : " + patient.getNom() + " " + patient.getPrenom());
            return p;
        });
        diffuseur.publier(new Evenement(TypeEvenement.ARRIVEE, passage.getId(), maintenant));
        return passage;
    }

    /** Premier tri d'un patient qui vient d'arriver (tri rapide, sans constantes). */
    public Passage trier(long passageId, NiveauTri niveau, Infirmier ioa) throws SQLException {
        return trier(passageId, niveau, ioa, Constantes.AUCUNE, null);
    }

    /** Premier tri, avec les constantes relevées et un commentaire facultatif. */
    public Passage trier(long passageId, NiveauTri niveau, Infirmier ioa, Constantes constantes, String commentaire)
            throws SQLException {
        return trier(passageId, niveau, ioa, constantes, commentaire, null);
    }

    /** Premier tri avec orientation vers une filière ({@code null} : médecine). */
    public Passage trier(long passageId, NiveauTri niveau, Infirmier ioa, Constantes constantes, String commentaire,
                         Filiere filiere) throws SQLException {
        return appliquerTri(passageId, niveau, ioa, commentaire, constantes, filiere,
                StatutPassage.ATTENTE_TRI, TypeEvenement.TRIAGE);
    }

    /** Re-tri d'un patient déjà en attente (aggravation ou amélioration). */
    public Passage retrier(long passageId, NiveauTri niveau, Infirmier ioa, String commentaire)
            throws SQLException {
        return retrier(passageId, niveau, ioa, Constantes.AUCUNE, commentaire);
    }

    /** Re-tri avec de nouvelles constantes. */
    public Passage retrier(long passageId, NiveauTri niveau, Infirmier ioa, Constantes constantes, String commentaire)
            throws SQLException {
        return retrier(passageId, niveau, ioa, constantes, commentaire, null);
    }

    /** Re-tri, avec éventuellement une nouvelle filière ({@code null} : la filière ne change pas). */
    public Passage retrier(long passageId, NiveauTri niveau, Infirmier ioa, Constantes constantes, String commentaire,
                           Filiere filiere) throws SQLException {
        return appliquerTri(passageId, niveau, ioa, commentaire, constantes, filiere,
                StatutPassage.EN_ATTENTE, TypeEvenement.RETRIAGE);
    }

    private Passage appliquerTri(long passageId, NiveauTri niveau, Infirmier ioa, String commentaire,
                                 Constantes constantes, Filiere filiere,
                                 StatutPassage statutAttendu, TypeEvenement type)
            throws SQLException {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Passage passage;
        verrou.writeLock().lock();
        try {
            // 1. Base de données, dans une transaction
            passage = bdd.transaction(c -> {
                Passage p = passageDao.trouverParId(c, passageId)
                        .orElseThrow(() -> new ErreurMetier(INTROUVABLE, "Passage " + passageId + " introuvable"));
                if (p.getStatut() != statutAttendu) {
                    throw new ErreurMetier(ETAT_INVALIDE, "Passage " + passageId + " au statut "
                            + p.getStatut() + " (attendu : " + statutAttendu + ")");
                }
                p.trier(niveau, ioa);
                if (filiere != null) {
                    p.orienter(filiere);         // sinon : filière inchangée (médecine au premier tri)
                }
                passageDao.mettreAJour(c, p);
                evaluationDao.inserer(c, new EvaluationTri(0, passageId, ioa.getId(), niveau, maintenant,
                        commentaire == null || commentaire.isBlank() ? null : commentaire.strip(), constantes));
                journalDao.ecrire(c, ioa.getId(), type.name(), "passage " + passageId + " : " + niveau
                        + ", " + p.getFiliere().getLibelle());
                return p;
            });
            // 2. Mémoire, seulement si la transaction a réussi
            if (file.contient(passageId)) {
                file.mettreAJour(passage);
            } else {
                file.ajouter(passage);
            }
        } finally {
            verrou.writeLock().unlock();
        }
        // 3. Notification, hors du verrou (un client lent ne bloque pas la file)
        diffuseur.publier(new Evenement(type, passageId, maintenant));
        return passage;
    }

    /** La file dans l'ordre de passage (copie, pour l'affichage). */
    public List<Passage> fileTriee() {
        verrou.readLock().lock();
        try {
            return file.instantane();
        } finally {
            verrou.readLock().unlock();
        }
    }

    /** Patients dont l'échéance est dépassée. */
    public List<Passage> patientsEnRetard() {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        List<Passage> resultat = new ArrayList<>();
        for (Passage p : fileTriee()) {
            if (p.estEnRetard(maintenant)) {
                resultat.add(p);
            }
        }
        return resultat;
    }

    public int tailleFile() {
        verrou.readLock().lock();
        try {
            return file.taille();
        } finally {
            verrou.readLock().unlock();
        }
    }

    /** Tous les passages arrivés aujourd'hui, du plus récent au plus ancien (écran de l'accueil). */
    public List<Passage> arriveesDuJour() throws SQLException {
        LocalDate jour = LocalDate.now(horloge);
        List<Passage> l = new ArrayList<>(bdd.lire(c -> passageDao.trouverArrivesEntre(c,
                jour.atStartOfDay(), jour.plusDays(1).atStartOfDay())));
        java.util.Collections.reverse(l);
        return l;
    }

    /** Patients arrivés et pas encore triés (pour l'écran de l'infirmier d'accueil). */
    public List<Passage> patientsATrier() throws SQLException {
        return bdd.lire(c -> passageDao.trouverParStatut(c, StatutPassage.ATTENTE_TRI));
    }

    // Accès réservés à ServiceAffectation (même paquetage), qui doit retirer
    // un patient de la file sous le même verrou.
    ReentrantReadWriteLock verrou() { return verrou; }
    FileTriage file()               { return file; }
}
