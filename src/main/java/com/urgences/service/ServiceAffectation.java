package com.urgences.service;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.dao.BoxDao;
import com.urgences.dao.JournalDao;
import com.urgences.dao.PassageDao;
import com.urgences.dao.UtilisateurDao;
import com.urgences.evenement.DiffuseurEvenements;
import com.urgences.evenement.Evenement;
import com.urgences.evenement.TypeEvenement;
import com.urgences.modele.Administrateur;
import com.urgences.modele.Box;
import com.urgences.modele.Ccmu;
import com.urgences.modele.Filiere;
import com.urgences.modele.Medecin;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Orientation;
import com.urgences.modele.Passage;
import com.urgences.modele.StatutPassage;
import com.urgences.triage.ChoixParFiliere;
import com.urgences.triage.FileTriage;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.Lock;

import static com.urgences.service.ErreurMetier.Code.*;

/** Prise en charge médicale : appel du patient suivant, installation en box, clôture. */
public class ServiceAffectation {

    private final BaseDeDonnees bdd;
    private final ServiceTriage triage;
    private final DiffuseurEvenements diffuseur;
    private final Clock horloge;

    private final PassageDao passageDao = new PassageDao();
    private final BoxDao boxDao = new BoxDao();
    private final JournalDao journalDao = new JournalDao();
    private final UtilisateurDao utilisateurDao = new UtilisateurDao();

    public ServiceAffectation(BaseDeDonnees bdd, ServiceTriage triage,
                              DiffuseurEvenements diffuseur, Clock horloge) {
        this.bdd = bdd;
        this.triage = triage;
        this.diffuseur = diffuseur;
        this.horloge = horloge;
    }

    /**
     * Le médecin appelle le patient le plus urgent, qui est installé dans le premier box libre.
     *
     * <p>Tout se fait sous le verrou d'écriture de la file : deux médecins qui appellent
     * en même temps n'obtiennent jamais le même patient.</p>
     *
     * @throws ErreurMetier AUCUN_PATIENT si la file est vide, AUCUN_BOX si tous les boxes sont occupés
     */
    public Affectation appelerPatientSuivant(Medecin medecin) throws SQLException {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        // Filières lues à chaque appel : un changement fait par l'administration s'applique aussitôt.
        Set<Filiere> filieres = bdd.lire(c -> utilisateurDao.filieres(c, medecin.getId()));
        Affectation affectation;
        Lock ecriture = triage.verrou().writeLock();
        ecriture.lock();
        try {
            FileTriage file = triage.file();
            ChoixParFiliere.Choix choix = ChoixParFiliere.choisir(file, filieres);
            if (choix == null) {
                throw new ErreurMetier(AUCUN_PATIENT, "Aucun patient en attente");
            }
            long passageId = choix.passage().getId();
            String precision = choix.renfort() ? " (renfort hors de ses filières)" : "";

            affectation = bdd.transaction(c -> {
                Passage choisi = choix.passage();
                Box box = boxDao.premierLibrePour(c, choisi.getFiliere(), choisi.getNiveauTri() == NiveauTri.ROUGE)
                        .orElseThrow(() -> new ErreurMetier(AUCUN_BOX, choisi.getFiliere() == null ? "Aucun box libre"
                                : "Aucun box libre pour la filière " + choisi.getFiliere().getLibelle().toLowerCase()));
                if (!boxDao.affecterSiLibre(c, box.getId(), passageId)) {
                    throw new ErreurMetier(AUCUN_BOX, box.getNom() + " vient d'être pris");
                }
                box.occuper(passageId);
                // On relit le passage en base plutôt que de modifier l'objet de la file :
                // si la transaction échoue, la file n'a pas été touchée.
                Passage p = passageDao.trouverParId(c, passageId).orElseThrow();
                p.prendreEnCharge(medecin, maintenant);
                passageDao.mettreAJour(c, p);
                journalDao.ecrire(c, medecin.getId(), "PRISE_EN_CHARGE",
                        "passage " + passageId + " en " + box.getNom() + precision);
                return new Affectation(p, box);
            });
            file.retirer(passageId);
        } finally {
            ecriture.unlock();
        }
        diffuseur.publier(new Evenement(TypeEvenement.PRISE_EN_CHARGE, affectation.passage().getId(), maintenant));
        return affectation;
    }

    /**
     * Fin de la prise en charge : CCMU, orientation, libération du box.
     * Seul le médecin qui a pris le patient en charge peut clôturer son passage.
     */
    public Passage cloturerPassage(long passageId, Ccmu ccmu, Orientation orientation, Medecin medecin)
            throws SQLException {
        return cloturerPassage(passageId, ccmu, orientation, null, medecin);
    }

    /** Clôture avec le diagnostic de sortie. */
    public Passage cloturerPassage(long passageId, Ccmu ccmu, Orientation orientation, String diagnostic,
                                   Medecin medecin) throws SQLException {
        LocalDateTime maintenant = LocalDateTime.now(horloge);
        Passage passage = bdd.transaction(c -> {
            Passage p = passageDao.trouverParId(c, passageId)
                    .orElseThrow(() -> new ErreurMetier(INTROUVABLE, "Passage " + passageId + " introuvable"));
            if (p.getStatut() != StatutPassage.EN_SOINS) {
                throw new ErreurMetier(ETAT_INVALIDE, "Passage " + passageId + " au statut " + p.getStatut());
            }
            if (!Objects.equals(p.getMedecinId(), medecin.getId())) {
                throw new ErreurMetier(INTERDIT, "Seul le médecin en charge peut clôturer ce passage");
            }
            p.cloturer(ccmu, orientation, diagnostic, maintenant);
            passageDao.mettreAJour(c, p);
            Box box = boxDao.trouverParPassage(c, passageId).orElse(null);
            if (box != null) {
                boxDao.liberer(c, box.getId());
            }
            journalDao.ecrire(c, medecin.getId(), "SORTIE",
                    "passage " + passageId + " : CCMU " + ccmu.getCode() + ", " + orientation);
            return p;
        });
        diffuseur.publier(new Evenement(TypeEvenement.SORTIE, passageId, maintenant));
        diffuseur.publier(new Evenement(TypeEvenement.BOX_LIBERE, passageId, maintenant));
        return passage;
    }

    /** Réserve un box à une filière (ou le rend partagé avec {@code null}). Réservé à l'administration. */
    public void reserverBox(Administrateur auteur, long boxId, Filiere filiere) throws SQLException {
        bdd.transaction(c -> {
            Box box = boxDao.trouverParId(c, boxId)
                    .orElseThrow(() -> new ErreurMetier(INTROUVABLE, "Box " + boxId + " introuvable"));
            boxDao.reserver(c, boxId, filiere);
            journalDao.ecrire(c, auteur.getId(), "BOX_FILIERE",
                    box.getNom() + " : " + (filiere == null ? "partagé" : filiere.getLibelle()));
            return null;
        });
    }

    /**
     * Patients actuellement en box, du dernier appelé au premier (écran de la salle d'attente).
     */
    public List<Affectation> appelsEnCours() throws SQLException {
        return bdd.lire(c -> {
            List<Affectation> appels = new java.util.ArrayList<>();
            for (Box b : boxDao.trouverTous(c)) {
                if (!b.isLibre()) {
                    passageDao.trouverParId(c, b.getPassageId()).ifPresent(p -> appels.add(new Affectation(p, b)));
                }
            }
            appels.sort(java.util.Comparator.comparing((Affectation a) -> a.passage().getDatePriseEnCharge()).reversed());
            return appels;
        });
    }

    public List<Box> etatBoxes() throws SQLException {
        return bdd.lire(boxDao::trouverTous);
    }

    /** Les patients actuellement en soins avec ce médecin. */
    public List<Passage> patientsEnSoins(Medecin medecin) throws SQLException {
        return bdd.lire(c -> passageDao.trouverParStatut(c, StatutPassage.EN_SOINS)).stream()
                .filter(p -> Objects.equals(p.getMedecinId(), medecin.getId()))
                .toList();
    }
}
