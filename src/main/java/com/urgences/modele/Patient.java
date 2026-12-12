package com.urgences.modele;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Set;

/**
 * Patient : son identité, ses informations administratives (saisies à l'accueil)
 * et la partie permanente de son dossier médical (antécédents, allergies, traitements),
 * communes à toutes ses venues aux urgences.
 */
public class Patient {

    private static final Set<String> GROUPES = Set.of("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-");

    private long id;                 // 0 tant que le patient n'est pas enregistré en base
    private final String nom;
    private final String prenom;
    private final LocalDate dateNaissance;
    private final String sexe;       // "F", "M" ou "X"
    private String telephone;

    // Administratif
    private String cin;
    private String adresse;
    private String contactNom;
    private String contactTelephone;
    private Couverture couverture;
    private String numeroCouverture;

    // Médical (soignants seulement)
    private String groupeSanguin;
    private String allergies;
    private String antecedents;
    private String traitements;

    public Patient(long id, String nom, String prenom,
                   LocalDate dateNaissance, String sexe, String telephone) {
        if (nom == null || nom.isBlank() || prenom == null || prenom.isBlank()) {
            throw new IllegalArgumentException("Le nom et le prénom sont obligatoires");
        }
        if (sexe != null && !sexe.matches("[FMX]")) {
            throw new IllegalArgumentException("Sexe invalide : " + sexe);
        }
        if (dateNaissance != null && dateNaissance.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("La date de naissance est dans le futur");
        }
        this.id = id;
        this.nom = nom.strip().toUpperCase();
        this.prenom = prenom.strip();
        this.dateNaissance = dateNaissance;
        this.sexe = sexe;
        this.telephone = vide(telephone);
    }

    /** Une chaîne vide ou blanche devient null. */
    private static String vide(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    // --- Administratif -------------------------------------------------

    /** Renseigne la partie administrative (agent d'accueil). */
    public void renseignerAdministratif(String cin, String telephone, String adresse, String contactNom,
                                       String contactTelephone, Couverture couverture, String numeroCouverture) {
        String c = vide(cin);
        if (c != null) {
            c = c.toUpperCase().replace(" ", "");
            if (!c.matches("[A-Z]{1,2}[0-9]{3,8}")) {
                throw new IllegalArgumentException("CIN invalide : 1 ou 2 lettres suivies de chiffres (ex. BK123456)");
            }
        }
        this.cin = c;
        this.telephone = vide(telephone);
        this.adresse = vide(adresse);
        this.contactNom = vide(contactNom);
        this.contactTelephone = vide(contactTelephone);
        this.couverture = couverture;
        this.numeroCouverture = vide(numeroCouverture);
    }

    // --- Médical -------------------------------------------------------

    /** Met à jour la partie médicale permanente du dossier (soignants). */
    public void renseignerMedical(String groupeSanguin, String allergies, String antecedents, String traitements) {
        String g = vide(groupeSanguin);
        if (g != null && !GROUPES.contains(g.toUpperCase())) {
            throw new IllegalArgumentException("Groupe sanguin invalide : " + groupeSanguin);
        }
        this.groupeSanguin = g == null ? null : g.toUpperCase();
        this.allergies = vide(allergies);
        this.antecedents = vide(antecedents);
        this.traitements = vide(traitements);
    }

    /** Âge en années révolues, ou null si la date de naissance est inconnue. */
    public Integer age(LocalDate aujourdHui) {
        return dateNaissance == null ? null : java.time.Period.between(dateNaissance, aujourdHui).getYears();
    }

    public long getId()                   { return id; }
    public void setId(long id)            { this.id = id; }
    public String getNom()                { return nom; }
    public String getPrenom()             { return prenom; }
    public LocalDate getDateNaissance()   { return dateNaissance; }
    public String getSexe()               { return sexe; }
    public String getTelephone()          { return telephone; }
    public String getCin()                { return cin; }
    public String getAdresse()            { return adresse; }
    public String getContactNom()         { return contactNom; }
    public String getContactTelephone()   { return contactTelephone; }
    public Couverture getCouverture()     { return couverture; }
    public String getNumeroCouverture()   { return numeroCouverture; }
    public String getGroupeSanguin()      { return groupeSanguin; }
    public String getAllergies()          { return allergies; }
    public String getAntecedents()        { return antecedents; }
    public String getTraitements()        { return traitements; }

    @Override
    public String toString() {
        return nom + " " + prenom + (dateNaissance != null ? " (né(e) le " + dateNaissance + ")" : "");
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Patient p && id != 0 && id == p.id;
    }

    @Override
    public int hashCode() {
        return id != 0 ? Long.hashCode(id) : Objects.hash(nom, prenom, dateNaissance);
    }
}
