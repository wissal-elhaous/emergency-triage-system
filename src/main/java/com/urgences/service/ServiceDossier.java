package com.urgences.service;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.dao.EvaluationTriDao;
import com.urgences.dao.JournalDao;
import com.urgences.dao.ObservationDao;
import com.urgences.dao.PassageDao;
import com.urgences.dao.PatientDao;
import com.urgences.dao.UtilisateurDao;
import com.urgences.modele.EvaluationTri;
import com.urgences.modele.Medecin;
import com.urgences.modele.Observation;
import com.urgences.modele.Passage;
import com.urgences.modele.Patient;
import com.urgences.modele.Soignant;
import com.urgences.modele.StatutPassage;
import com.urgences.modele.Utilisateur;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.urgences.service.ErreurMetier.Code.*;

/**
 * Dossier médical du patient : fiche permanente (antécédents, allergies, traitements),
 * historique des passages, évaluations de tri et observations médicales.
 *
 * <p><b>Secret médical.</b> Les méthodes qui lisent ou écrivent des données médicales
 * demandent un {@link Soignant} : un agent d'accueil ou un administrateur ne peut pas les
 * appeler, le compilateur l'interdit. Chaque ouverture de dossier est inscrite au journal,
 * comme dans un système d'information hospitalier (traçabilité des accès).</p>
 */
public class ServiceDossier {

    private final BaseDeDonnees bdd;
    private final Clock horloge;
    private final PatientDao patientDao = new PatientDao();
    private final PassageDao passageDao = new PassageDao();
    private final EvaluationTriDao evaluationDao = new EvaluationTriDao();
    private final ObservationDao observationDao = new ObservationDao();
    private final UtilisateurDao utilisateurDao = new UtilisateurDao();
    private final JournalDao journalDao = new JournalDao();

    public ServiceDossier(BaseDeDonnees bdd, Clock horloge) {
        this.bdd = bdd;
        this.horloge = horloge;
    }

    /** Fiche et historique des passages d'un patient. */
    public record Dossier(Patient patient, List<Passage> passages) { }

    /**
     * Recherche de patients déjà venus (nom, CIN ou téléphone), pour ne pas créer de doublon.
     * Ne renvoie que l'identité et l'administratif : l'appelant n'expose rien de médical.
     */
    public List<Patient> rechercher(String texte) throws SQLException {
        if (texte == null || texte.strip().length() < 2) {
            throw new ErreurMetier(REQUETE_INVALIDE, "Tapez au moins 2 caractères");
        }
        return bdd.lire(c -> patientDao.rechercher(c, texte));
    }

    /** Ouvre le dossier d'un patient. L'accès est journalisé. */
    public Dossier dossier(long patientId, Soignant lecteur) throws SQLException {
        return bdd.transaction(c -> {
            Patient p = patientDao.trouverParId(c, patientId)
                    .orElseThrow(() -> new ErreurMetier(INTROUVABLE, "Patient " + patientId + " introuvable"));
            journalDao.ecrire(c, lecteur.getId(), "CONSULTATION_DOSSIER",
                    "patient " + patientId + " : " + p.getNom() + " " + p.getPrenom());
            return new Dossier(p, passageDao.trouverParPatient(c, patientId));
        });
    }

    /** Antécédents, allergies, traitements, groupe sanguin. */
    public Patient mettreAJourAntecedents(long patientId, String groupeSanguin, String allergies,
                                          String antecedents, String traitements, Soignant auteur)
            throws SQLException {
        return bdd.transaction(c -> {
            Patient p = patientDao.trouverParId(c, patientId)
                    .orElseThrow(() -> new ErreurMetier(INTROUVABLE, "Patient " + patientId + " introuvable"));
            p.renseignerMedical(groupeSanguin, allergies, antecedents, traitements);
            patientDao.mettreAJourMedical(c, p);
            journalDao.ecrire(c, auteur.getId(), "MAJ_ANTECEDENTS", "patient " + patientId);
            return p;
        });
    }

    public List<EvaluationTri> evaluations(long passageId, Soignant lecteur) throws SQLException {
        return bdd.lire(c -> evaluationDao.historique(c, passageId));
    }

    public List<Observation> observations(long passageId, Soignant lecteur) throws SQLException {
        return bdd.lire(c -> observationDao.parPassage(c, passageId));
    }

    /**
     * Ajoute une observation. Tout médecin peut écrire (avis d'un confrère), mais seulement
     * pendant la prise en charge : un dossier clôturé ne se modifie plus.
     */
    public Observation observer(long passageId, String texte, Medecin medecin) throws SQLException {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        return bdd.transaction(c -> {
            Passage p = passageDao.trouverParId(c, passageId)
                    .orElseThrow(() -> new ErreurMetier(INTROUVABLE, "Passage " + passageId + " introuvable"));
            if (p.getStatut() != StatutPassage.EN_SOINS) {
                throw new ErreurMetier(ETAT_INVALIDE, "On ne peut écrire une observation que pendant la prise en charge");
            }
            Observation o;
            try {
                o = new Observation(0, passageId, medecin.getId(), maintenant, texte);
            } catch (IllegalArgumentException e) {
                throw new ErreurMetier(REQUETE_INVALIDE, e.getMessage());
            }
            long id = observationDao.inserer(c, o);
            journalDao.ecrire(c, medecin.getId(), "OBSERVATION", "passage " + passageId);
            return new Observation(id, o.passageId(), o.medecinId(), o.date(), o.texte());
        });
    }

    /** Nom affichable de chaque utilisateur (pour signer les évaluations et observations). */
    public Map<Long, String> nomsDesUtilisateurs() throws SQLException {
        Map<Long, String> noms = new HashMap<>();
        for (Utilisateur u : bdd.lire(utilisateurDao::trouverTous)) {
            noms.put(u.getId(), u.getPrenom() + " " + u.getNom());
        }
        return noms;
    }
}
