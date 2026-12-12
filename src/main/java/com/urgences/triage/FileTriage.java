package com.urgences.triage;

import com.urgences.modele.Passage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * File de priorité des patients en attente : tas binaire min indexé, écrit à la main.
 *
 * <p>Le tas est stocké dans une liste : les enfants de la case {@code i} sont
 * {@code 2i+1} et {@code 2i+2}, son parent est {@code (i-1)/2}. La case 0 contient
 * toujours le patient le plus urgent.</p>
 *
 * <p>La table {@code positions} associe l'identifiant de chaque passage à sa case.
 * Elle permet de retrouver un patient en O(1) pour le retrier ou le retirer,
 * là où {@link java.util.PriorityQueue#remove(Object)} coûte O(n).</p>
 *
 * <table>
 *   <caption>Complexités (n = nombre de patients en attente)</caption>
 *   <tr><td>ajouter, extraire, mettreAJour, retirer</td><td>O(log n)</td></tr>
 *   <tr><td>consulter, contient, taille</td><td>O(1)</td></tr>
 *   <tr><td>instantane (liste triée pour l'affichage)</td><td>O(n log n)</td></tr>
 * </table>
 *
 * <p><b>Cette classe n'est pas thread-safe</b> : c'est {@code ServiceTriage}
 * qui la protège avec un verrou.</p>
 */
public class FileTriage {

    private final List<Passage> tas = new ArrayList<>();
    private final Map<Long, Integer> positions = new HashMap<>();
    private final Comparator<Passage> comparateur;

    public FileTriage() {
        this(new ComparateurUrgence());
    }

    public FileTriage(Comparator<Passage> comparateur) {
        this.comparateur = Objects.requireNonNull(comparateur);
    }

    // ------------------------------------------------------------------
    // Opérations publiques
    // ------------------------------------------------------------------

    /** Ajoute un passage trié. O(log n). */
    public void ajouter(Passage p) {
        Objects.requireNonNull(p, "passage");
        if (p.getNiveauTri() == null) {
            throw new IllegalArgumentException("Le passage " + p.getId() + " n'est pas trié");
        }
        if (positions.containsKey(p.getId())) {
            throw new IllegalArgumentException("Le passage " + p.getId() + " est déjà dans la file");
        }
        tas.add(p);
        positions.put(p.getId(), tas.size() - 1);
        monter(tas.size() - 1);
    }

    /** Le passage le plus urgent, sans le retirer, ou {@code null} si la file est vide. O(1). */
    public Passage consulter() {
        return tas.isEmpty() ? null : tas.get(0);
    }

    /** Retire et renvoie le passage le plus urgent, ou {@code null} si la file est vide. O(log n). */
    public Passage extraire() {
        return tas.isEmpty() ? null : retirerA(0);
    }

    /**
     * Replace un passage après un changement de priorité (re-tri). O(log n).
     * Le passage fourni remplace celui de même identifiant.
     *
     * @throws NoSuchElementException si le passage n'est pas dans la file
     */
    public void mettreAJour(Passage p) {
        Objects.requireNonNull(p, "passage");
        Integer i = positions.get(p.getId());
        if (i == null) {
            throw new NoSuchElementException("Le passage " + p.getId() + " n'est pas dans la file");
        }
        tas.set(i, p);
        if (!monter(i)) {
            descendre(i);
        }
    }

    /** Retire un passage quelconque (départ sans soins, par exemple). O(log n). */
    public Passage retirer(long passageId) {
        Integer i = positions.get(passageId);
        return i == null ? null : retirerA(i);
    }

    public boolean contient(long passageId) {
        return positions.containsKey(passageId);
    }

    public int taille() {
        return tas.size();
    }

    public boolean estVide() {
        return tas.isEmpty();
    }

    /** Vide la file (avant de la reconstruire depuis la base). */
    public void vider() {
        tas.clear();
        positions.clear();
    }

    /**
     * Le plus urgent des passages qui vérifient la condition (par exemple : ceux d'une filière),
     * sans le retirer, ou {@code null} s'il n'y en a aucun. O(n) : on parcourt tout le tas,
     * car l'ordre du tas ne dit rien des éléments d'une filière en particulier.
     */
    public Passage premierParmi(java.util.function.Predicate<Passage> condition) {
        Passage meilleur = null;
        for (Passage p : tas) {
            if (condition.test(p) && (meilleur == null || comparateur.compare(p, meilleur) < 0)) {
                meilleur = p;
            }
        }
        return meilleur;
    }

    /** Copie de la file dans l'ordre de passage, pour l'affichage. O(n log n). */
    public List<Passage> instantane() {
        List<Passage> copie = new ArrayList<>(tas);
        copie.sort(comparateur);
        return copie;
    }

    // ------------------------------------------------------------------
    // Mécanique du tas
    // ------------------------------------------------------------------

    /** Retire l'élément de la case i en le remplaçant par le dernier. */
    private Passage retirerA(int i) {
        int dernier = tas.size() - 1;
        echanger(i, dernier);
        Passage retire = tas.remove(dernier);
        positions.remove(retire.getId());
        if (i < tas.size() && !monter(i)) {   // l'élément déplacé peut devoir monter OU descendre
            descendre(i);
        }
        return retire;
    }

    /** Fait remonter la case i tant qu'elle est plus urgente que son parent. Renvoie vrai si elle a bougé. */
    private boolean monter(int i) {
        boolean deplace = false;
        while (i > 0) {
            int parent = (i - 1) / 2;
            if (comparateur.compare(tas.get(i), tas.get(parent)) >= 0) {
                break;
            }
            echanger(i, parent);
            i = parent;
            deplace = true;
        }
        return deplace;
    }

    /** Fait descendre la case i tant qu'un de ses enfants est plus urgent qu'elle. */
    private void descendre(int i) {
        int n = tas.size();
        while (true) {
            int gauche = 2 * i + 1;
            int droite = gauche + 1;
            int plusUrgent = i;
            if (gauche < n && comparateur.compare(tas.get(gauche), tas.get(plusUrgent)) < 0) {
                plusUrgent = gauche;
            }
            if (droite < n && comparateur.compare(tas.get(droite), tas.get(plusUrgent)) < 0) {
                plusUrgent = droite;
            }
            if (plusUrgent == i) {
                return;
            }
            echanger(i, plusUrgent);
            i = plusUrgent;
        }
    }

    private void echanger(int i, int j) {
        if (i == j) {
            return;
        }
        Passage a = tas.get(i);
        Passage b = tas.get(j);
        tas.set(i, b);
        tas.set(j, a);
        positions.put(b.getId(), i);
        positions.put(a.getId(), j);
    }

    /** Vérifie la propriété de tas et la cohérence de l'index (utilisé par les tests). */
    boolean estCoherent() {
        if (positions.size() != tas.size()) {
            return false;
        }
        for (int i = 0; i < tas.size(); i++) {
            if (positions.get(tas.get(i).getId()) != i) {
                return false;
            }
            if (i > 0 && comparateur.compare(tas.get(i), tas.get((i - 1) / 2)) < 0) {
                return false;
            }
        }
        return true;
    }
}
