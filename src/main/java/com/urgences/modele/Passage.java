package com.urgences.modele;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Une venue d'un patient aux urgences, de l'arrivée à la sortie.
 *
 * <p>Cycle de vie : ATTENTE_TRI -> EN_ATTENTE -> EN_SOINS -> TERMINE.
 * Chaque méthode vérifie que la transition est autorisée et lève
 * {@link IllegalStateException} sinon.</p>
 *
 * <p><b>Attention :</b> si le passage se trouve dans une {@code FileTriage},
 * tout changement de niveau doit être suivi de {@code FileTriage.mettreAJour},
 * sinon le tas n'est plus ordonné.</p>
 */
public class Passage {

    private long id;                          // 0 tant que non enregistré ; croissant = ordre d'arrivée
    private final Patient patient;
    private final String motif;
    private final LocalDateTime dateArrivee;
    private StatutPassage statut;

    private NiveauTri niveauTri;
    private LocalDateTime echeance;
    private Long infirmierId;

    private Long medecinId;
    private LocalDateTime datePriseEnCharge;

    private Ccmu ccmu;
    private Orientation orientation;
    private String diagnostic;
    private LocalDateTime dateSortie;

    private ModeArrivee modeArrivee;
    private Long enregistrePar;

    private Filiere filiere;

    /** Nouveau passage, à l'arrivée du patient. */
    public Passage(long id, Patient patient, String motif, LocalDateTime dateArrivee) {
        if (motif == null || motif.isBlank()) {
            throw new IllegalArgumentException("Le motif de recours est obligatoire");
        }
        this.id = id;
        this.patient = Objects.requireNonNull(patient, "patient");
        this.motif = motif.strip();
        this.dateArrivee = Objects.requireNonNull(dateArrivee, "dateArrivee");
        this.statut = StatutPassage.ATTENTE_TRI;
    }

    /**
     * Reconstitue un passage lu en base, avec tous ses champs.
     * Réservé aux DAO : aucune règle de transition n'est vérifiée ici.
     */
    public static Passage reconstituer(long id, Patient patient, String motif,
                                       LocalDateTime dateArrivee, StatutPassage statut,
                                       NiveauTri niveauTri, LocalDateTime echeance, Long infirmierId,
                                       Long medecinId, LocalDateTime datePriseEnCharge,
                                       Ccmu ccmu, Orientation orientation, LocalDateTime dateSortie) {
        Passage p = new Passage(id, patient, motif, dateArrivee);
        p.statut = Objects.requireNonNull(statut);
        p.niveauTri = niveauTri;
        p.echeance = echeance;
        p.infirmierId = infirmierId;
        p.medecinId = medecinId;
        p.datePriseEnCharge = datePriseEnCharge;
        p.ccmu = ccmu;
        p.orientation = orientation;
        p.dateSortie = dateSortie;
        return p;
    }

    // ------------------------------------------------------------------
    // Transitions
    // ------------------------------------------------------------------

    /**
     * Tri (ou re-tri) par l'infirmier d'accueil.
     * L'échéance est toujours calculée depuis l'heure d'ARRIVÉE : un patient
     * qui s'aggrave après une longue attente remonte donc tout en haut de son niveau.
     */
    public void trier(NiveauTri niveau, Infirmier ioa) {
        Objects.requireNonNull(niveau, "niveau");
        Objects.requireNonNull(ioa, "ioa");
        if (statut != StatutPassage.ATTENTE_TRI && statut != StatutPassage.EN_ATTENTE) {
            throw new IllegalStateException("Impossible de trier un passage au statut " + statut);
        }
        this.niveauTri = niveau;
        this.echeance = niveau.echeance(dateArrivee);
        this.infirmierId = ioa.getId();
        this.statut = StatutPassage.EN_ATTENTE;
        if (filiere == null) {
            filiere = Filiere.MEDECINE;          // un patient trié a toujours une filière
        }
    }

    /**
     * Orientation vers une filière de soins, décidée par l'IOA au moment du tri.
     * Possible tant que le patient n'a pas été pris en charge.
     */
    public void orienter(Filiere filiere) {
        Objects.requireNonNull(filiere, "filiere");
        if (statut != StatutPassage.ATTENTE_TRI && statut != StatutPassage.EN_ATTENTE) {
            throw new IllegalStateException("Impossible de changer la filière d'un passage au statut " + statut);
        }
        this.filiere = filiere;
    }

    /** Réservé aux DAO : relit la filière enregistrée. */
    public void restaurerFiliere(Filiere filiere) {
        this.filiere = filiere;
    }

    public Filiere getFiliere() {
        return filiere;
    }

    /** Le médecin prend le patient en charge. */
    public void prendreEnCharge(Medecin medecin, LocalDateTime moment) {
        Objects.requireNonNull(medecin, "medecin");
        Objects.requireNonNull(moment, "moment");
        exigerStatut(StatutPassage.EN_ATTENTE, "prendre en charge");
        this.medecinId = medecin.getId();
        this.datePriseEnCharge = moment;
        this.statut = StatutPassage.EN_SOINS;
    }

    /** Fin du passage sans diagnostic écrit. */
    public void cloturer(Ccmu ccmu, Orientation orientation, LocalDateTime moment) {
        cloturer(ccmu, orientation, null, moment);
    }

    /** Fin du passage : le médecin renseigne la CCMU, l'orientation et le diagnostic de sortie. */
    public void cloturer(Ccmu ccmu, Orientation orientation, String diagnostic, LocalDateTime moment) {
        Objects.requireNonNull(ccmu, "ccmu");
        Objects.requireNonNull(orientation, "orientation");
        Objects.requireNonNull(moment, "moment");
        exigerStatut(StatutPassage.EN_SOINS, "clôturer");
        this.ccmu = ccmu;
        this.orientation = orientation;
        this.diagnostic = diagnostic == null || diagnostic.isBlank() ? null : diagnostic.strip();
        this.dateSortie = moment;
        this.statut = StatutPassage.TERMINE;
    }

    private void exigerStatut(StatutPassage attendu, String action) {
        if (statut != attendu) {
            throw new IllegalStateException("Impossible de " + action
                    + " : statut " + statut + " (attendu : " + attendu + ")");
        }
    }

    // ------------------------------------------------------------------
    // Calculs
    // ------------------------------------------------------------------

    /** Vrai si le patient attend encore alors que son échéance est dépassée. */
    public boolean estEnRetard(LocalDateTime maintenant) {
        return statut == StatutPassage.EN_ATTENTE && maintenant.isAfter(echeance);
    }

    /** Attente depuis l'arrivée, jusqu'à la prise en charge ou jusqu'à maintenant. */
    public Duration dureeAttente(LocalDateTime maintenant) {
        LocalDateTime fin = datePriseEnCharge != null ? datePriseEnCharge : maintenant;
        return Duration.between(dateArrivee, fin);
    }

    // ------------------------------------------------------------------
    // Accesseurs
    // ------------------------------------------------------------------

    public long getId()                       { return id; }
    public void setId(long id)                { this.id = id; }
    public Patient getPatient()               { return patient; }
    public String getMotif()                  { return motif; }
    public LocalDateTime getDateArrivee()     { return dateArrivee; }
    public StatutPassage getStatut()          { return statut; }
    public NiveauTri getNiveauTri()           { return niveauTri; }
    public LocalDateTime getEcheance()        { return echeance; }
    public Long getInfirmierId()              { return infirmierId; }
    public Long getMedecinId()                { return medecinId; }
    public LocalDateTime getDatePriseEnCharge() { return datePriseEnCharge; }
    public Ccmu getCcmu()                     { return ccmu; }
    public Orientation getOrientation()       { return orientation; }
    public LocalDateTime getDateSortie()      { return dateSortie; }
    public String getDiagnostic()             { return diagnostic; }
    public ModeArrivee getModeArrivee()       { return modeArrivee; }
    public Long getEnregistrePar()            { return enregistrePar; }

    /** Informations d'accueil : comment le patient est arrivé et qui l'a enregistré. */
    public void renseignerAccueil(ModeArrivee mode, Long auteurId) {
        this.modeArrivee = mode;
        this.enregistrePar = auteurId;
    }

    /** Réservé aux DAO (relecture) : le diagnostic se fixe normalement à la clôture. */
    public void restaurerDiagnostic(String diagnostic) {
        this.diagnostic = diagnostic;
    }

    @Override
    public String toString() {
        return "Passage " + id + " [" + statut
                + (niveauTri != null ? ", " + niveauTri.getCouleur() + ", échéance " + echeance : "")
                + "] " + patient.getNom() + " " + patient.getPrenom() + " : " + motif;
    }
}
