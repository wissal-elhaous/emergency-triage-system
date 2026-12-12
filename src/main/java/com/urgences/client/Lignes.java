package com.urgences.client;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/** Lignes renvoyées par le serveur, converties en objets pour les tableaux. */
public final class Lignes {

    private Lignes() { }

    private static LocalDateTime date(String s) {
        return s == null || s.isEmpty() ? null : LocalDateTime.parse(s);
    }

    /** Ligne de FILE. */
    public record Attente(long id, String nom, String prenom, int niveau, String couleur,
                          LocalDateTime echeance, String motif, LocalDateTime arrivee, boolean enRetard,
                          String filiere) {

        public static Attente depuis(List<String> c) {
            return new Attente(Long.parseLong(c.get(0)), c.get(1), c.get(2), Integer.parseInt(c.get(3)),
                    c.get(4), date(c.get(5)), c.get(6), date(c.get(7)), "1".equals(c.get(8)),
                    c.size() > 10 ? c.get(10) : "");
        }

        /** Nom de la filière pour l'affichage. */
        public String libelleFiliere() {
            return Lignes.libelleFiliere(filiere);
        }

        public String patient() {
            return nom + " " + prenom;
        }

        /** Minutes d'attente depuis l'arrivée. */
        public long attenteMinutes(LocalDateTime maintenant) {
            return Duration.between(arrivee, maintenant).toMinutes();
        }

        /** Minutes avant l'échéance (négatif si dépassée). */
        public long margeMinutes(LocalDateTime maintenant) {
            return Duration.between(maintenant, echeance).toMinutes();
        }
    }

    /** Ligne de A_TRIER. */
    public record ATrier(long id, String nom, String prenom, LocalDateTime arrivee, String motif) {

        public static ATrier depuis(List<String> c) {
            return new ATrier(Long.parseLong(c.get(0)), c.get(1), c.get(2), date(c.get(3)), c.get(4));
        }

        public String patient() {
            return nom + " " + prenom;
        }
    }

    /** Ligne de BOXES. */
    public record BoxEtat(long id, String nom, boolean libre, String passageId, String filiere) {

        public static BoxEtat depuis(List<String> c) {
            return new BoxEtat(Long.parseLong(c.get(0)), c.get(1), "1".equals(c.get(2)), c.get(3),
                    c.size() > 4 ? c.get(4) : "");
        }
    }

    /** « TRAUMATOLOGIE » devient « Traumatologie » ; vide reste vide. */
    public static String libelleFiliere(String code) {
        if (code == null || code.isEmpty()) {
            return "";
        }
        try {
            return com.urgences.modele.Filiere.valueOf(code).getLibelle();
        } catch (IllegalArgumentException e) {
            return code;
        }
    }

    /** Ligne de MES_PATIENTS. */
    public record EnSoins(long id, String nom, String prenom, String motif, int niveau, LocalDateTime depuis,
                          String filiere) {

        public static EnSoins depuis(List<String> c) {
            return new EnSoins(Long.parseLong(c.get(0)), c.get(1), c.get(2), c.get(3),
                    Integer.parseInt(c.get(4)), date(c.get(5)), c.size() > 7 ? c.get(7) : "");
        }

        public String patient() {
            return nom + " " + prenom;
        }
    }

    /** Ligne de JOURNAL. */
    public record Journal(String date, String utilisateurId, String action, String details) {

        public static Journal depuis(List<String> c) {
            return new Journal(c.get(0).replace('T', ' '), c.get(1), c.get(2), c.get(3));
        }
    }

    /** Ligne de STATS. */
    public record Stat(int niveau, int nombre, long attenteMinutes, double taux) {

        public static Stat depuis(List<String> c) {
            return new Stat(Integer.parseInt(c.get(0)), Integer.parseInt(c.get(1)),
                    Long.parseLong(c.get(2)), Double.parseDouble(c.get(3)));
        }
    }
}
