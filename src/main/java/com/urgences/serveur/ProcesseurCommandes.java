package com.urgences.serveur;

import com.urgences.evenement.ObservateurUrgences;
import com.urgences.modele.Administrateur;
import com.urgences.modele.Box;
import com.urgences.modele.Ccmu;
import com.urgences.modele.Constantes;
import com.urgences.modele.Couverture;
import com.urgences.modele.EntreeJournal;
import com.urgences.modele.EvaluationTri;
import com.urgences.modele.Filiere;
import com.urgences.modele.Infirmier;
import com.urgences.modele.Medecin;
import com.urgences.modele.ModeArrivee;
import com.urgences.modele.NiveauTri;
import com.urgences.modele.Observation;
import com.urgences.modele.Orientation;
import com.urgences.modele.Passage;
import com.urgences.modele.Patient;
import com.urgences.modele.PeutEnregistrerArrivee;
import com.urgences.modele.Role;
import com.urgences.modele.Soignant;
import com.urgences.modele.Utilisateur;
import com.urgences.protocole.Requete;
import com.urgences.service.Affectation;
import com.urgences.service.ErreurMetier;
import com.urgences.service.StatistiqueFiliere;
import com.urgences.service.StatistiqueNiveau;
import com.urgences.triage.AideAuTri;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import static com.urgences.dao.ConversionSql.texte;
import static com.urgences.service.ErreurMetier.Code.*;

/**
 * Exécute les commandes du protocole pour UN utilisateur, quel que soit le transport
 * (socket TCP du client JavaFX ou HTTP du navigateur).
 *
 * <p>Il mémorise l'utilisateur connecté et vérifie son rôle à chaque commande. Une fois
 * connecté, l'observateur fourni est abonné aux événements ; il est désabonné à la fermeture.
 * Avec un observateur {@code null}, aucun abonnement n'est fait (la passerelle web abonne
 * plutôt chaque flux d'événements ouvert par le navigateur).</p>
 */
public class ProcesseurCommandes {

    private static final Logger LOG = Logger.getLogger(ProcesseurCommandes.class.getName());

    private final Services services;
    private final ObservateurUrgences observateur;
    private volatile Utilisateur utilisateur;
    private volatile boolean abonne;
    private volatile boolean deconnexionDemandee;

    public ProcesseurCommandes(Services services, ObservateurUrgences observateur) {
        this.services = services;
        this.observateur = observateur;
    }

    public Utilisateur utilisateur() {
        return utilisateur;
    }

    public boolean deconnexionDemandee() {
        return deconnexionDemandee;
    }

    /** Désabonne l'observateur. À appeler quand la connexion se termine. */
    public void fermer() {
        if (abonne && observateur != null) {
            services.diffuseur().desabonner(observateur);
            abonne = false;
        }
    }

    /** Exécute une requête. Ne lève jamais d'exception : toute erreur devient une réponse ERR. */
    public Reponse traiter(Requete r) {
        try {
            return executer(r);
        } catch (ErreurMetier e) {
            return Reponse.erreur(e.getCode().name(), e.getMessage());
        } catch (IllegalArgumentException | IndexOutOfBoundsException | DateTimeParseException e) {
            return Reponse.erreur(REQUETE_INVALIDE.name(), e.getMessage());
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.SEVERE, "Erreur interne sur la commande " + r.commande(), e);
            // Le détail reste dans les logs du serveur : on ne l'envoie pas au client.
            return Reponse.erreur("ERREUR_INTERNE", "Erreur interne du serveur");
        }
    }

    private Reponse executer(Requete r) throws SQLException {
        return switch (r.commande()) {
            case "CONNEXION"         -> connexion(r);
            case "DECONNEXION"       -> deconnexion();
            case "PING"              -> Reponse.succes();
            case "ARRIVEE"           -> arrivee(r);
            case "ARRIVEES_JOUR"     -> arriveesDuJour();
            case "RECHERCHE_PATIENT" -> rechercherPatient(r);
            case "SUGGERER_NIVEAU"   -> suggererNiveau(r);
            case "DOSSIER"           -> dossier(r);
            case "HISTORIQUE"        -> historique(r);
            case "EVALUATIONS"       -> evaluations(r);
            case "OBSERVATIONS"      -> observations(r);
            case "OBSERVER"          -> observer(r);
            case "ANTECEDENTS"       -> antecedents(r);
            case "TRIER"             -> trier(r);
            case "RETRIER"           -> retrier(r);
            case "A_TRIER"           -> aTrier();
            case "FILE"              -> file();
            case "BOXES"             -> boxes();
            case "APPELER_SUIVANT"   -> appelerSuivant();
            case "MES_PATIENTS"      -> mesPatients();
            case "CLOTURER"          -> cloturer(r);
            case "STATS"             -> stats(r);
            case "CREER_UTILISATEUR" -> creerUtilisateur(r);
            case "JOURNAL"           -> journal(r);
            case "COMPTES"           -> comptes();
            case "FILIERES_MEDECIN"  -> filieresMedecin(r);
            case "BOX_FILIERE"       -> boxFiliere(r);
            case "MES_FILIERES"      -> mesFilieres();
            case "STATS_FILIERES"    -> statsFilieres(r);
            case "REINIT_MDP"        -> reinitialiserMotDePasse(r);
            case "ETAT_COMPTE"       -> etatCompte(r);
            case "CHANGER_MDP"       -> changerMotDePasse(r);
            default -> throw new IllegalArgumentException("Commande inconnue : " + r.commande());
        };
    }

    // --- Connexion ---------------------------------------------------------

    private Reponse connexion(Requete r) throws SQLException {
        r.exigerArguments(2);
        Utilisateur u = services.authentification().connecter(r.argument(0), r.argument(1).toCharArray());
        utilisateur = u;
        if (!abonne && observateur != null) {
            services.diffuseur().abonner(observateur);
            abonne = true;
        }
        return Reponse.succes(u.getId(), u.getRole(), u.getNom(), u.getPrenom());
    }

    private Reponse deconnexion() {
        deconnexionDemandee = true;
        fermer();
        utilisateur = null;
        return Reponse.succes();
    }

    // --- Infirmier ---------------------------------------------------------

    /**
     * ARRIVEE nom, prénom, naissance, sexe, motif                                    (forme courte)
     * ARRIVEE ... + cin, téléphone, adresse, contact, tél. contact, couverture,
     *             n° de couverture, mode d'arrivée, id du patient s'il est déjà connu (forme complète)
     */
    private Reponse arrivee(Requete r) throws SQLException {
        PeutEnregistrerArrivee auteur = exiger(PeutEnregistrerArrivee.class);
        if (r.arguments().size() != 5 && r.arguments().size() != 14) {
            throw new IllegalArgumentException("ARRIVEE attend 5 ou 14 arguments, reçu " + r.arguments().size());
        }
        String naissance = r.argumentOuNull(2);
        long idConnu = r.arguments().size() == 14 && r.argumentOuNull(13) != null ? r.argumentLong(13) : 0;
        Patient patient = new Patient(idConnu, r.argument(0), r.argument(1),
                naissance == null ? null : LocalDate.parse(naissance), r.argumentOuNull(3), null);
        ModeArrivee mode = null;
        if (r.arguments().size() == 14) {
            String couverture = r.argumentOuNull(10);
            patient.renseignerAdministratif(r.argumentOuNull(5), r.argumentOuNull(6), r.argumentOuNull(7),
                    r.argumentOuNull(8), r.argumentOuNull(9),
                    couverture == null ? null : Couverture.valueOf(couverture), r.argumentOuNull(11));
            String m = r.argumentOuNull(12);
            mode = m == null ? null : ModeArrivee.valueOf(m);
        }
        Passage p = services.triage().enregistrerArrivee(patient, r.argument(4), mode, auteur);
        return Reponse.succes(p.getId(), patient.getId());
    }

    /** Arrivées du jour, sans aucune information médicale (écran de l'accueil). */
    private Reponse arriveesDuJour() throws SQLException {
        exigerRole(Role.AGENT_ACCUEIL, Role.INFIRMIER);
        List<List<Object>> lignes = new ArrayList<>();
        for (Passage p : services.triage().arriveesDuJour()) {
            lignes.add(ligne(p.getId(), p.getPatient().getNom(), p.getPatient().getPrenom(),
                    texte(p.getDateArrivee()), p.getStatut(), p.getModeArrivee(), p.getPatient().getId()));
        }
        return Reponse.liste(lignes);
    }

    /** Patients déjà connus : identité et administratif seulement. */
    private Reponse rechercherPatient(Requete r) throws SQLException {
        exigerRole(Role.AGENT_ACCUEIL, Role.INFIRMIER, Role.MEDECIN);
        r.exigerArguments(1);
        List<List<Object>> lignes = new ArrayList<>();
        for (Patient p : services.dossier().rechercher(r.argument(0))) {
            lignes.add(ligne(p.getId(), p.getNom(), p.getPrenom(), texte(p.getDateNaissance()), p.getSexe(),
                    p.getCin(), p.getTelephone(), p.getAdresse(), p.getContactNom(), p.getContactTelephone(),
                    p.getCouverture(), p.getNumeroCouverture()));
        }
        return Reponse.liste(lignes);
    }

    /** TRIER id, niveau  |  TRIER id, niveau, 9 constantes, commentaire */
    private Reponse trier(Requete r) throws SQLException {
        Infirmier ioa = exiger(Infirmier.class);
        if (r.arguments().size() == 2) {
            services.triage().trier(r.argumentLong(0), niveau(r, 1), ioa);
        } else if (r.arguments().size() == 13) {
            services.triage().trier(r.argumentLong(0), niveau(r, 1), ioa, constantes(r, 2), r.argumentOuNull(11),
                    filiere(r, 12));
        } else {
            r.exigerArguments(12);
            services.triage().trier(r.argumentLong(0), niveau(r, 1), ioa, constantes(r, 2), r.argumentOuNull(11));
        }
        return Reponse.succes();
    }

    /** RETRIER id, niveau, commentaire  |  RETRIER id, niveau, 9 constantes, commentaire */
    private Reponse retrier(Requete r) throws SQLException {
        Infirmier ioa = exiger(Infirmier.class);
        if (r.arguments().size() == 3) {
            services.triage().retrier(r.argumentLong(0), niveau(r, 1), ioa, r.argumentOuNull(2));
        } else if (r.arguments().size() == 13) {
            services.triage().retrier(r.argumentLong(0), niveau(r, 1), ioa, constantes(r, 2), r.argumentOuNull(11),
                    filiere(r, 12));
        } else {
            r.exigerArguments(12);
            services.triage().retrier(r.argumentLong(0), niveau(r, 1), ioa, constantes(r, 2), r.argumentOuNull(11));
        }
        return Reponse.succes();
    }

    /** Niveau minimal suggéré par les constantes, suivi des raisons. */
    private Reponse suggererNiveau(Requete r) {
        exiger(Infirmier.class);
        r.exigerArguments(9);
        AideAuTri.Suggestion s = AideAuTri.suggerer(constantes(r, 0));
        List<Object> donnees = new ArrayList<>();
        donnees.add(s.niveau() == null ? null : s.niveau().getNiveau());
        donnees.addAll(s.raisons());
        return Reponse.succes(donnees.toArray());
    }

    /** Lit 9 constantes à partir de l'argument i (vide = non mesurée ; virgule décimale acceptée). */
    private static Constantes constantes(Requete r, int i) {
        return new Constantes(entier(r, i), entier(r, i + 1), entier(r, i + 2), entier(r, i + 3),
                entier(r, i + 4), decimal(r, i + 5), entier(r, i + 6), entier(r, i + 7), decimal(r, i + 8));
    }

    private static Integer entier(Requete r, int i) {
        String v = r.argumentOuNull(i);
        if (v == null) {
            return null;
        }
        try {
            return Integer.valueOf(v.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Nombre entier attendu : " + v);
        }
    }

    private static Double decimal(Requete r, int i) {
        String v = r.argumentOuNull(i);
        if (v == null) {
            return null;
        }
        try {
            return Double.valueOf(v.strip().replace(',', '.'));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Nombre attendu : " + v);
        }
    }

    private Reponse aTrier() throws SQLException {
        exiger(Infirmier.class);
        List<List<Object>> lignes = new ArrayList<>();
        for (Passage p : services.triage().patientsATrier()) {
            lignes.add(ligne(p.getId(), p.getPatient().getNom(), p.getPatient().getPrenom(),
                    texte(p.getDateArrivee()), p.getMotif(), p.getPatient().getId()));
        }
        return Reponse.liste(lignes);
    }

    // --- File et boxes -------------------------------------------------------

    private Reponse file() {
        exigerRole(Role.INFIRMIER, Role.MEDECIN);
        LocalDateTime maintenant = LocalDateTime.now();
        List<List<Object>> lignes = new ArrayList<>();
        for (Passage p : services.triage().fileTriee()) {
            lignes.add(ligne(p.getId(), p.getPatient().getNom(), p.getPatient().getPrenom(),
                    p.getNiveauTri().getNiveau(), p.getNiveauTri().getCouleur(), texte(p.getEcheance()),
                    p.getMotif(), texte(p.getDateArrivee()), p.estEnRetard(maintenant) ? 1 : 0,
                    p.getPatient().getId(), p.getFiliere() == null ? "" : p.getFiliere().name()));
        }
        return Reponse.liste(lignes);
    }

    private Reponse boxes() throws SQLException {
        exigerConnecte();
        List<List<Object>> lignes = new ArrayList<>();
        for (Box b : services.affectation().etatBoxes()) {
            lignes.add(ligne(b.getId(), b.getNom(), b.isLibre() ? 1 : 0, b.getPassageId(),
                    b.getFiliere() == null ? "" : b.getFiliere().name()));
        }
        return Reponse.liste(lignes);
    }

    // --- Médecin -------------------------------------------------------------

    private Reponse appelerSuivant() throws SQLException {
        Medecin medecin = exiger(Medecin.class);
        Affectation a = services.affectation().appelerPatientSuivant(medecin);
        Passage p = a.passage();
        return Reponse.succes(p.getId(), a.box().getNom(), p.getPatient().getNom(), p.getPatient().getPrenom(),
                p.getMotif(), p.getNiveauTri().getNiveau());
    }

    private Reponse mesPatients() throws SQLException {
        Medecin medecin = exiger(Medecin.class);
        List<List<Object>> lignes = new ArrayList<>();
        for (Passage p : services.affectation().patientsEnSoins(medecin)) {
            lignes.add(ligne(p.getId(), p.getPatient().getNom(), p.getPatient().getPrenom(), p.getMotif(),
                    p.getNiveauTri().getNiveau(), texte(p.getDatePriseEnCharge()), p.getPatient().getId(),
                    p.getFiliere() == null ? "" : p.getFiliere().name()));
        }
        return Reponse.liste(lignes);
    }

    private Reponse cloturer(Requete r) throws SQLException {
        Medecin medecin = exiger(Medecin.class);
        if (r.arguments().size() != 3 && r.arguments().size() != 4) {
            throw new IllegalArgumentException("CLOTURER attend 3 ou 4 arguments");
        }
        String diagnostic = r.arguments().size() == 4 ? r.argumentOuNull(3) : null;
        services.affectation().cloturerPassage(r.argumentLong(0), Ccmu.depuisCode(r.argument(1)),
                Orientation.valueOf(r.argument(2).toUpperCase()), diagnostic, medecin);
        return Reponse.succes();
    }

    // --- Dossier médical (soignants seulement) -----------------------------

    private Reponse dossier(Requete r) throws SQLException {
        Soignant lecteur = exiger(Soignant.class);
        r.exigerArguments(1);
        Patient p = services.dossier().dossier(r.argumentLong(0), lecteur).patient();
        return Reponse.succes(p.getId(), p.getNom(), p.getPrenom(), texte(p.getDateNaissance()), p.getSexe(),
                p.getCin(), p.getTelephone(), p.getCouverture(), p.getGroupeSanguin(), p.getAllergies(),
                p.getAntecedents(), p.getTraitements(), p.getContactNom(), p.getContactTelephone());
    }

    private Reponse historique(Requete r) throws SQLException {
        Soignant lecteur = exiger(Soignant.class);
        r.exigerArguments(1);
        List<List<Object>> lignes = new ArrayList<>();
        List<Passage> passages = new ArrayList<>(services.dossier().dossier(r.argumentLong(0), lecteur).passages());
        for (Passage p : passages) {
            lignes.add(ligne(p.getId(), texte(p.getDateArrivee()), p.getMotif(),
                    p.getNiveauTri() == null ? null : p.getNiveauTri().getNiveau(), p.getStatut(),
                    p.getCcmu() == null ? null : p.getCcmu().getCode(), p.getOrientation(), p.getDiagnostic(),
                    texte(p.getDateSortie())));
        }
        return Reponse.liste(lignes);
    }

    private Reponse evaluations(Requete r) throws SQLException {
        Soignant lecteur = exiger(Soignant.class);
        r.exigerArguments(1);
        Map<Long, String> noms = services.dossier().nomsDesUtilisateurs();
        List<List<Object>> lignes = new ArrayList<>();
        for (EvaluationTri e : services.dossier().evaluations(r.argumentLong(0), lecteur)) {
            Constantes k = e.constantes();
            lignes.add(ligne(texte(e.date()), e.niveau().getNiveau(), noms.get(e.infirmierId()), e.commentaire(),
                    k.taSystolique(), k.taDiastolique(), k.frequenceCardiaque(), k.frequenceRespiratoire(),
                    k.saturation(), k.temperature(), k.douleur(), k.glasgow(), k.glycemie()));
        }
        return Reponse.liste(lignes);
    }

    private Reponse observations(Requete r) throws SQLException {
        Soignant lecteur = exiger(Soignant.class);
        r.exigerArguments(1);
        Map<Long, String> noms = services.dossier().nomsDesUtilisateurs();
        List<List<Object>> lignes = new ArrayList<>();
        for (Observation o : services.dossier().observations(r.argumentLong(0), lecteur)) {
            lignes.add(ligne(texte(o.date()), noms.get(o.medecinId()), o.texte()));
        }
        return Reponse.liste(lignes);
    }

    private Reponse observer(Requete r) throws SQLException {
        Medecin medecin = exiger(Medecin.class);
        r.exigerArguments(2);
        Observation o = services.dossier().observer(r.argumentLong(0), r.argument(1), medecin);
        return Reponse.succes(o.id());
    }

    private Reponse antecedents(Requete r) throws SQLException {
        Soignant auteur = exiger(Soignant.class);
        r.exigerArguments(5);
        services.dossier().mettreAJourAntecedents(r.argumentLong(0), r.argumentOuNull(1), r.argumentOuNull(2),
                r.argumentOuNull(3), r.argumentOuNull(4), auteur);
        return Reponse.succes();
    }

    // --- Statistiques et administration ------------------------------------

    private Reponse stats(Requete r) throws SQLException {
        exigerRole(Role.MEDECIN, Role.ADMIN);
        r.exigerArguments(1);
        List<List<Object>> lignes = new ArrayList<>();
        for (StatistiqueNiveau s : services.statistiques().parNiveau(LocalDate.parse(r.argument(0)))) {
            lignes.add(ligne(s.niveau().getNiveau(), s.nombrePrisEnCharge(), s.attenteMoyenne().toMinutes(),
                    String.format(Locale.ROOT, "%.2f", s.tauxRespectDelai())));
        }
        return Reponse.liste(lignes);
    }

    private Reponse creerUtilisateur(Requete r) throws SQLException {
        Administrateur admin = exiger(Administrateur.class);
        if (r.arguments().size() != 6) {
            r.exigerArguments(5);
        }
        Utilisateur u = services.authentification().creerUtilisateur(admin, r.argument(0),
                r.argument(1).toCharArray(), Role.valueOf(r.argument(2).toUpperCase()),
                r.argument(3), r.argument(4), r.arguments().size() == 6 ? filieres(r.argument(5)) : Set.of());
        return Reponse.succes(u.getId());
    }

    private Reponse journal(Requete r) throws SQLException {
        exiger(Administrateur.class);
        r.exigerArguments(1);
        List<List<Object>> lignes = new ArrayList<>();
        for (EntreeJournal e : services.journal().dernieres((int) r.argumentLong(0))) {
            lignes.add(ligne(texte(e.date()), e.utilisateurId(), e.action(), e.details()));
        }
        return Reponse.liste(lignes);
    }

    // --- Gestion des comptes -------------------------------------------------

    /** FILIERES_MEDECIN id codes : codes séparés par des virgules, vide = polyvalent. */
    private Reponse filieresMedecin(Requete r) throws SQLException {
        Administrateur admin = exiger(Administrateur.class);
        if (r.arguments().size() == 1) {
            services.authentification().definirFilieres(admin, r.argumentLong(0), Set.of());
        } else {
            r.exigerArguments(2);
            services.authentification().definirFilieres(admin, r.argumentLong(0), filieres(r.argument(1)));
        }
        return Reponse.succes();
    }

    /** BOX_FILIERE id [code] : réserve un box à une filière ; sans code, le box redevient partagé. */
    private Reponse boxFiliere(Requete r) throws SQLException {
        Administrateur admin = exiger(Administrateur.class);
        Filiere f = r.arguments().size() >= 2 ? filiere(r, 1) : null;
        services.affectation().reserverBox(admin, r.argumentLong(0), f);
        return Reponse.succes();
    }

    /** MES_FILIERES : les filières du médecin connecté (aucune ligne = polyvalent). */
    private Reponse mesFilieres() throws SQLException {
        Medecin medecin = exiger(Medecin.class);
        List<List<Object>> lignes = new ArrayList<>();
        for (Filiere f : services.authentification().filieres(medecin.getId())) {
            lignes.add(ligne(f.name()));
        }
        return Reponse.liste(lignes);
    }

    /** STATS_FILIERES jour : une ligne par filière. */
    private Reponse statsFilieres(Requete r) throws SQLException {
        exigerRole(Role.MEDECIN, Role.ADMIN);
        r.exigerArguments(1);
        List<List<Object>> lignes = new ArrayList<>();
        for (StatistiqueFiliere s : services.statistiques().parFiliere(LocalDate.parse(r.argument(0)))) {
            lignes.add(ligne(s.filiere().name(), s.orientes(), s.enAttente(), s.nombrePrisEnCharge(),
                    s.attenteMoyenne().toMinutes(), String.format(Locale.ROOT, "%.2f", s.tauxRespectDelai())));
        }
        return Reponse.liste(lignes);
    }

    private static Filiere filiere(Requete r, int i) {
        String code = r.argumentOuNull(i);
        if (code == null) {
            return null;
        }
        try {
            return Filiere.valueOf(code.strip().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ErreurMetier(ErreurMetier.Code.REQUETE_INVALIDE, "Filière inconnue : " + code);
        }
    }

    private static Set<Filiere> filieres(String codes) {
        Set<Filiere> resultat = java.util.EnumSet.noneOf(Filiere.class);
        if (codes == null) {
            return resultat;
        }
        for (String code : codes.split(",")) {
            if (!code.isBlank()) {
                try {
                    resultat.add(Filiere.valueOf(code.strip().toUpperCase()));
                } catch (IllegalArgumentException e) {
                    throw new ErreurMetier(ErreurMetier.Code.REQUETE_INVALIDE, "Filière inconnue : " + code);
                }
            }
        }
        return resultat;
    }

    private static String codes(Set<Filiere> filieres) {
        return filieres.stream().map(Filiere::name).collect(java.util.stream.Collectors.joining(","));
    }

    private Reponse comptes() throws SQLException {
        Administrateur admin = exiger(Administrateur.class);
        List<List<Object>> lignes = new ArrayList<>();
        for (var compte : services.authentification().listerComptes(admin)) {
            Utilisateur u = compte.utilisateur();
            lignes.add(ligne(u.getId(), u.getLogin(), u.getRole(), u.getNom(), u.getPrenom(),
                    u.isActif() ? 1 : 0, texte(compte.derniereConnexion()), codes(compte.filieres())));
        }
        return Reponse.liste(lignes);
    }

    private Reponse reinitialiserMotDePasse(Requete r) throws SQLException {
        Administrateur admin = exiger(Administrateur.class);
        r.exigerArguments(2);
        services.authentification().reinitialiserMotDePasse(admin, r.argumentLong(0), r.argument(1).toCharArray());
        return Reponse.succes();
    }

    private Reponse etatCompte(Requete r) throws SQLException {
        Administrateur admin = exiger(Administrateur.class);
        r.exigerArguments(2);
        services.authentification().changerEtat(admin, r.argumentLong(0), "1".equals(r.argument(1)));
        return Reponse.succes();
    }

    private Reponse changerMotDePasse(Requete r) throws SQLException {
        Utilisateur u = exigerConnecte();
        r.exigerArguments(2);
        services.authentification().changerSonMotDePasse(u, r.argument(0).toCharArray(), r.argument(1).toCharArray());
        return Reponse.succes();
    }

    // ------------------------------------------------------------------
    // Contrôle des droits
    // ------------------------------------------------------------------

    /**
     * Vérifie qu'un utilisateur est connecté ET que son compte est toujours actif :
     * un compte désactivé par l'administration perd ses sessions ouvertes immédiatement.
     */
    private Utilisateur exigerConnecte() {
        Utilisateur u = utilisateur;
        if (u == null) {
            throw new ErreurMetier(NON_AUTHENTIFIE, "Connectez-vous d'abord");
        }
        boolean actif;
        try {
            actif = services.authentification().estActif(u.getId());
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        if (!actif) {
            deconnexion();
            throw new ErreurMetier(NON_AUTHENTIFIE, "Votre compte a été désactivé");
        }
        return u;
    }

    private void exigerRole(Role... roles) {
        Utilisateur u = exigerConnecte();
        for (Role role : roles) {
            if (u.getRole() == role) {
                return;
            }
        }
        throw new ErreurMetier(INTERDIT, "Action non autorisée pour le rôle " + u.getRole());
    }

    /**
     * Vérifie le rôle et renvoie l'utilisateur avec son type précis : on peut ensuite
     * appeler les services qui exigent un {@code Infirmier} ou un {@code Medecin}.
     */
    private <T> T exiger(Class<T> type) {
        Utilisateur u = exigerConnecte();
        if (!type.isInstance(u)) {
            throw new ErreurMetier(INTERDIT, "Action non autorisée pour le rôle " + u.getRole());
        }
        return type.cast(u);
    }

    private static NiveauTri niveau(Requete r, int i) {
        return NiveauTri.depuisNiveau((int) r.argumentLong(i));
    }

    private static List<Object> ligne(Object... champs) {
        return Arrays.asList(champs);     // accepte les valeurs null
    }
}
