package com.urgences.service;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.dao.JournalDao;
import com.urgences.dao.UtilisateurDao;
import com.urgences.modele.Administrateur;
import com.urgences.modele.Filiere;
import com.urgences.modele.Role;
import com.urgences.modele.Utilisateur;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.Optional;

import static com.urgences.service.ErreurMetier.Code.*;

/**
 * Comptes et connexion. Les mots de passe sont hachés avec PBKDF2-HMAC-SHA256
 * (inclus dans le JDK, aucune bibliothèque externe).
 *
 * <p>Format stocké dans {@code hash_mdp} : {@code pbkdf2-sha256$<itérations>$<empreinte Base64>}.
 * Le nombre d'itérations est enregistré avec l'empreinte : on peut l'augmenter plus tard
 * sans rendre les anciens mots de passe invalides.</p>
 */
public class ServiceAuthentification {

    /** Recommandation OWASP pour PBKDF2-HMAC-SHA256. */
    public static final int ITERATIONS_PAR_DEFAUT = 600_000;
    public static final int LONGUEUR_MIN_MDP = 8;

    private static final String ALGORITHME = "PBKDF2WithHmacSHA256";
    private static final int TAILLE_SEL = 16;          // octets
    private static final int TAILLE_EMPREINTE = 256;   // bits

    private final BaseDeDonnees bdd;
    private final int iterations;
    private final SecureRandom hasard = new SecureRandom();
    private final UtilisateurDao utilisateurDao = new UtilisateurDao();
    private final JournalDao journalDao = new JournalDao();

    /** Empreinte factice, calculée quand le login n'existe pas (voir connecter). */
    private final String empreinteFactice;
    private final String selFactice;

    public ServiceAuthentification(BaseDeDonnees bdd) {
        this(bdd, ITERATIONS_PAR_DEFAUT);
    }

    /** @param iterations nombre d'itérations PBKDF2 (réduit dans les tests pour aller plus vite) */
    public ServiceAuthentification(BaseDeDonnees bdd, int iterations) {
        this.bdd = bdd;
        this.iterations = iterations;
        this.selFactice = Base64.getEncoder().encodeToString(new byte[TAILLE_SEL]);
        this.empreinteFactice = hacher("factice".toCharArray(), new byte[TAILLE_SEL], iterations);
    }

    /**
     * Vérifie le login et le mot de passe.
     * Le message d'erreur est le même que le login existe ou non, pour ne pas révéler les comptes.
     * Le tableau {@code mdp} est effacé après usage.
     */
    public Utilisateur connecter(String login, char[] mdp) throws SQLException {
        try {
            Optional<Utilisateur> trouve = bdd.lire(c -> utilisateurDao.trouverParLogin(c, login));
            // Même si le login n'existe pas, on calcule une empreinte : la réponse prend le même
            // temps dans les deux cas, ce qui empêche de deviner les logins en mesurant le délai.
            String hashStocke = trouve.map(Utilisateur::getHashMdp).orElse(empreinteFactice);
            String sel = trouve.map(Utilisateur::getSel).orElse(selFactice);
            boolean correct = verifier(mdp, hashStocke, sel);

            if (trouve.isEmpty() || !correct || !trouve.get().isActif()) {
                bdd.transaction(c -> {
                    journalDao.ecrire(c, null, "ECHEC_CONNEXION", "login : " + login);
                    return null;
                });
                throw new ErreurMetier(IDENTIFIANTS_INVALIDES, "Login ou mot de passe incorrect");
            }
            Utilisateur u = trouve.get();
            bdd.transaction(c -> {
                journalDao.ecrire(c, u.getId(), "CONNEXION", u.getLogin());
                return null;
            });
            return u;
        } finally {
            Arrays.fill(mdp, '\0');
        }
    }

    /** Création d'un compte par un administrateur. */
    public Utilisateur creerUtilisateur(Administrateur auteur, String login, char[] mdp, Role role,
                                        String nom, String prenom) throws SQLException {
        return creer(auteur.getId(), login, mdp, role, nom, prenom);
    }

    /** Crée un médecin rattaché à des filières (vide = polyvalent). */
    public Utilisateur creerUtilisateur(Administrateur auteur, String login, char[] mdp, Role role,
                                        String nom, String prenom, Set<Filiere> filieres) throws SQLException {
        Utilisateur u = creer(auteur.getId(), login, mdp, role, nom, prenom);
        if (role == Role.MEDECIN && filieres != null && !filieres.isEmpty()) {
            definirFilieres(auteur, u.getId(), filieres);
        }
        return u;
    }

    // ------------------------------------------------------------------
    // Gestion des comptes (administration)
    // ------------------------------------------------------------------

    /** Change les filières d'un médecin. Un ensemble vide le rend polyvalent. */
    public void definirFilieres(Administrateur auteur, long medecinId, Set<Filiere> filieres) throws SQLException {
        bdd.transaction(c -> {
            Utilisateur u = compte(c, medecinId);
            if (u.getRole() != Role.MEDECIN) {
                throw new ErreurMetier(ErreurMetier.Code.REQUETE_INVALIDE, "Seuls les médecins ont des filières");
            }
            utilisateurDao.definirFilieres(c, medecinId, filieres);
            journalDao.ecrire(c, auteur.getId(), "FILIERES", u.getLogin() + " : "
                    + (filieres.isEmpty() ? "polyvalent" : filieres.stream().map(Filiere::getLibelle)
                    .collect(java.util.stream.Collectors.joining(", "))));
            return null;
        });
    }

    /** Filières d'un médecin (vide = polyvalent). */
    public Set<Filiere> filieres(long medecinId) throws SQLException {
        return bdd.lire(c -> utilisateurDao.filieres(c, medecinId));
    }

    /** Un compte et la date de sa dernière connexion (null s'il ne s'est jamais connecté). */
    public record Compte(Utilisateur utilisateur, java.time.LocalDateTime derniereConnexion, Set<Filiere> filieres) { }

    /** Tous les comptes, avec leur dernière connexion. */
    public List<Compte> listerComptes(Administrateur auteur) throws SQLException {
        return bdd.lire(c -> {
            List<Compte> comptes = new ArrayList<>();
            for (Utilisateur u : utilisateurDao.trouverTous(c)) {
                comptes.add(new Compte(u, journalDao.derniereConnexion(c, u.getId()),
                        u.getRole() == Role.MEDECIN ? utilisateurDao.filieres(c, u.getId()) : Set.of()));
            }
            return comptes;
        });
    }

    /**
     * Donne un nouveau mot de passe à un utilisateur qui a oublié le sien.
     * L'administrateur ne voit jamais l'ancien : il en fixe un nouveau, provisoire.
     */
    public void reinitialiserMotDePasse(Administrateur auteur, long utilisateurId, char[] nouveau) throws SQLException {
        try {
            verifierLongueur(nouveau);
            String[] hashEtSel = hacherAvecNouveauSel(nouveau);
            bdd.transaction(c -> {
                Utilisateur u = compte(c, utilisateurId);
                u.changerMotDePasse(hashEtSel[0], hashEtSel[1]);
                utilisateurDao.mettreAJour(c, u);
                journalDao.ecrire(c, auteur.getId(), "REINIT_MDP", u.getLogin());
                return null;
            });
        } finally {
            Arrays.fill(nouveau, '\0');
        }
    }

    /**
     * Désactive ou réactive un compte. Un compte désactivé ne peut plus se connecter,
     * et ses sessions ouvertes sont fermées à la requête suivante. On ne supprime jamais
     * un compte : le journal doit pouvoir dire qui a fait quoi, même après un départ.
     *
     * @throws ErreurMetier INTERDIT pour se désactiver soi-même ou désactiver le dernier administrateur
     */
    public void changerEtat(Administrateur auteur, long utilisateurId, boolean actif) throws SQLException {
        if (!actif && utilisateurId == auteur.getId()) {
            throw new ErreurMetier(INTERDIT, "Vous ne pouvez pas désactiver votre propre compte");
        }
        bdd.transaction(c -> {
            Utilisateur u = compte(c, utilisateurId);
            if (!actif && u.getRole() == Role.ADMIN) {
                long adminsActifs = utilisateurDao.trouverTous(c).stream()
                        .filter(x -> x.getRole() == Role.ADMIN && x.isActif()).count();
                if (adminsActifs <= 1) {
                    throw new ErreurMetier(INTERDIT, "Impossible de désactiver le dernier administrateur actif");
                }
            }
            u.setActif(actif);
            utilisateurDao.mettreAJour(c, u);
            journalDao.ecrire(c, auteur.getId(), actif ? "REACTIVATION" : "DESACTIVATION", u.getLogin());
            return null;
        });
    }

    /** Chaque utilisateur change son propre mot de passe (par exemple le mot de passe provisoire). */
    public void changerSonMotDePasse(Utilisateur u, char[] ancien, char[] nouveau) throws SQLException {
        try {
            Utilisateur enBase = bdd.lire(c -> compte(c, u.getId()));
            if (!verifier(ancien, enBase.getHashMdp(), enBase.getSel())) {
                throw new ErreurMetier(IDENTIFIANTS_INVALIDES, "Le mot de passe actuel est incorrect");
            }
            verifierLongueur(nouveau);
            String[] hashEtSel = hacherAvecNouveauSel(nouveau);
            bdd.transaction(c -> {
                enBase.changerMotDePasse(hashEtSel[0], hashEtSel[1]);
                utilisateurDao.mettreAJour(c, enBase);
                journalDao.ecrire(c, u.getId(), "CHANGEMENT_MDP", u.getLogin());
                return null;
            });
        } finally {
            Arrays.fill(ancien, '\0');
            Arrays.fill(nouveau, '\0');
        }
    }

    /** Vrai si le compte existe et est actif (vérifié à chaque requête d'une session ouverte). */
    public boolean estActif(long utilisateurId) throws SQLException {
        return bdd.lire(c -> utilisateurDao.trouverParId(c, utilisateurId)).map(Utilisateur::isActif).orElse(false);
    }

    private Utilisateur compte(java.sql.Connection c, long id) throws SQLException {
        return utilisateurDao.trouverParId(c, id)
                .orElseThrow(() -> new ErreurMetier(INTROUVABLE, "Compte " + id + " introuvable"));
    }

    private static void verifierLongueur(char[] mdp) {
        if (mdp.length < LONGUEUR_MIN_MDP) {
            throw new ErreurMetier(REQUETE_INVALIDE,
                    "Le mot de passe doit contenir au moins " + LONGUEUR_MIN_MDP + " caractères");
        }
    }

    /** [empreinte, sel en Base64] pour un nouveau mot de passe. */
    private String[] hacherAvecNouveauSel(char[] mdp) {
        byte[] sel = new byte[TAILLE_SEL];
        hasard.nextBytes(sel);
        return new String[]{hacher(mdp, sel, iterations), Base64.getEncoder().encodeToString(sel)};
    }

    /** Vrai si au moins un compte administrateur existe. */
    public boolean adminExiste() throws SQLException {
        return bdd.lire(c -> utilisateurDao.existeAvecRole(c, Role.ADMIN));
    }

    /**
     * Au premier lancement, crée le compte « admin » s'il n'existe aucun administrateur.
     *
     * @return vrai si le compte a été créé
     */
    public boolean creerAdminSiAbsent(char[] mdpInitial) throws SQLException {
        if (bdd.lire(c -> utilisateurDao.existeAvecRole(c, Role.ADMIN))) {
            Arrays.fill(mdpInitial, '\0');
            return false;
        }
        creer(null, "admin", mdpInitial, Role.ADMIN, "ADMINISTRATEUR", "Compte", true);
        return true;
    }

    private Utilisateur creer(Long auteurId, String login, char[] mdp, Role role,
                              String nom, String prenom) throws SQLException {
        return creer(auteurId, login, mdp, role, nom, prenom, false);
    }

    private Utilisateur creer(Long auteurId, String login, char[] mdp, Role role,
                              String nom, String prenom, boolean initial) throws SQLException {
        try {
            if (login == null || !login.matches("[a-zA-Z0-9._-]{3,30}")) {
                throw new ErreurMetier(REQUETE_INVALIDE,
                        "Login invalide : 3 à 30 caractères parmi lettres, chiffres, . _ -");
            }
            if (mdp.length < LONGUEUR_MIN_MDP) {
                throw new ErreurMetier(REQUETE_INVALIDE,
                        "Le mot de passe doit contenir au moins " + LONGUEUR_MIN_MDP + " caractères");
            }
            byte[] sel = new byte[TAILLE_SEL];
            hasard.nextBytes(sel);
            String hash = hacher(mdp, sel, iterations);
            Utilisateur u = Utilisateur.creer(role, 0, login, hash,
                    Base64.getEncoder().encodeToString(sel), nom, prenom, true);

            return bdd.transaction(c -> {
                if (utilisateurDao.trouverParLogin(c, login).isPresent()) {
                    throw new ErreurMetier(DEJA_EXISTANT, "Le login " + login + " existe déjà");
                }
                utilisateurDao.inserer(c, u);
                journalDao.ecrire(c, auteurId, initial ? "CREATION_ADMIN_INITIAL" : "CREATION_UTILISATEUR",
                        login + " (" + role + ")");
                return u;
            });
        } finally {
            Arrays.fill(mdp, '\0');
        }
    }

    // ------------------------------------------------------------------
    // PBKDF2
    // ------------------------------------------------------------------

    static String hacher(char[] mdp, byte[] sel, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(mdp, sel, iterations, TAILLE_EMPREINTE);
        try {
            byte[] empreinte = SecretKeyFactory.getInstance(ALGORITHME).generateSecret(spec).getEncoded();
            return "pbkdf2-sha256$" + iterations + "$" + Base64.getEncoder().encodeToString(empreinte);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 indisponible dans ce JDK", e);
        } finally {
            spec.clearPassword();
        }
    }

    /** Comparaison en temps constant ({@link MessageDigest#isEqual}), pour ne rien révéler par la durée. */
    static boolean verifier(char[] mdp, String hashStocke, String selBase64) {
        String[] parties = hashStocke.split("\\$");
        if (parties.length != 3 || !parties[0].equals("pbkdf2-sha256")) {
            return false;
        }
        int iterationsStockees = Integer.parseInt(parties[1]);
        byte[] sel = Base64.getDecoder().decode(selBase64);
        String recalcule = hacher(mdp, sel, iterationsStockees);
        return MessageDigest.isEqual(recalcule.getBytes(), hashStocke.getBytes());
    }
}
