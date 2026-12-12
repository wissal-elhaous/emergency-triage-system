package com.urgences.modele;

/** Box de soins. Un box libre n'accueille aucun passage. */
public class Box {

    private final long id;
    private final String nom;
    private Long passageId;          // null si le box est libre
    private Filiere filiere;         // null : box partagé par toutes les filières

    public Box(long id, String nom, Long passageId) {
        this(id, nom, passageId, null);
    }

    public Box(long id, String nom, Long passageId, Filiere filiere) {
        this.id = id;
        this.nom = nom;
        this.passageId = passageId;
        this.filiere = filiere;
    }

    /** Filière à laquelle le box est réservé, ou {@code null} s'il est partagé. */
    public Filiere getFiliere() { return filiere; }

    public void reserver(Filiere filiere) {
        this.filiere = filiere;
    }

    public long getId()         { return id; }
    public String getNom()      { return nom; }
    public Long getPassageId()  { return passageId; }
    public boolean isLibre()    { return passageId == null; }

    public void occuper(long passageId) {
        if (!isLibre()) {
            throw new IllegalStateException(nom + " est déjà occupé");
        }
        this.passageId = passageId;
    }

    public void liberer() {
        this.passageId = null;
    }

    @Override
    public String toString() {
        return nom + (isLibre() ? " (libre)" : " (passage " + passageId + ")");
    }
}
