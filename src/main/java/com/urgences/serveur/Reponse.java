package com.urgences.serveur;

import com.urgences.protocole.Protocole;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Réponse à une commande, indépendante du transport.
 * Le serveur TCP l'écrit en lignes de texte ({@link #enLignes}), la passerelle web en JSON.
 *
 * @param donnees champs qui suivent {@code OK|num}
 * @param lignes  lignes d'une réponse en liste, ou null pour une réponse simple
 */
public record Reponse(boolean ok, List<Object> donnees, List<List<Object>> lignes,
                      String code, String message) {

    public static Reponse succes(Object... donnees) {
        // Arrays.asList et non List.of : une donnée peut être null (champ non renseigné)
        return new Reponse(true, Collections.unmodifiableList(Arrays.asList(donnees)), null, null, null);
    }

    public static Reponse liste(List<List<Object>> lignes) {
        return new Reponse(true, List.of(), List.copyOf(lignes), null, null);
    }

    public static Reponse erreur(String code, String message) {
        return new Reponse(false, List.of(), null, code, message);
    }

    public boolean estListe() {
        return lignes != null;
    }

    /** Format du protocole texte : {@code OK|num|...}, {@code OK|num|n} + n lignes, ou {@code ERR|num|...}. */
    public List<String> enLignes(long numero) {
        if (!ok) {
            return List.of(Protocole.joindre("ERR", numero, code, message));
        }
        List<String> resultat = new ArrayList<>();
        if (estListe()) {
            resultat.add(Protocole.joindre("OK", numero, lignes.size()));
            for (List<Object> l : lignes) {
                Object[] champs = new Object[l.size() + 2];
                champs[0] = "LIGNE";
                champs[1] = numero;
                for (int i = 0; i < l.size(); i++) {
                    champs[i + 2] = l.get(i);
                }
                resultat.add(Protocole.joindre(champs));
            }
        } else {
            Object[] champs = new Object[donnees.size() + 2];
            champs[0] = "OK";
            champs[1] = numero;
            for (int i = 0; i < donnees.size(); i++) {
                champs[i + 2] = donnees.get(i);
            }
            resultat.add(Protocole.joindre(champs));
        }
        return resultat;
    }
}
