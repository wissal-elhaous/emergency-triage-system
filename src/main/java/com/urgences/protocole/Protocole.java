package com.urgences.protocole;

import java.util.ArrayList;
import java.util.List;

/**
 * Format des messages échangés entre clients et serveur : une ligne de texte UTF-8
 * par message, champs séparés par {@code |}.
 *
 * <p>Échappement d'un champ : {@code \} devient {@code \\}, {@code |} devient {@code \|},
 * un retour à la ligne devient {@code \n} et un retour chariot {@code \r}.
 * Une valeur absente ({@code null}) est envoyée comme un champ vide.</p>
 *
 * <p>Classe partagée par le serveur ET le client : les deux côtés parlent la même langue.</p>
 */
public final class Protocole {

    public static final int PORT_PAR_DEFAUT = 5050;
    public static final char SEPARATEUR = '|';

    private Protocole() { }

    /** Échappe un champ pour qu'il ne casse pas la ligne. */
    public static String echapper(String champ) {
        if (champ == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(champ.length());
        for (char ch : champ.toCharArray()) {
            switch (ch) {
                case '\\' -> sb.append("\\\\");
                case '|'  -> sb.append("\\|");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                default   -> sb.append(ch);
            }
        }
        return sb.toString();
    }

    /** Construit une ligne à partir de ses champs (chacun est échappé). */
    public static String joindre(Object... champs) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < champs.length; i++) {
            if (i > 0) {
                sb.append(SEPARATEUR);
            }
            sb.append(echapper(champs[i] == null ? null : champs[i].toString()));
        }
        return sb.toString();
    }

    /**
     * Découpe une ligne en champs et retire l'échappement. Parcours unique : O(longueur).
     *
     * @throws IllegalArgumentException si la ligne contient une séquence d'échappement invalide
     */
    public static List<String> decouper(String ligne) {
        List<String> champs = new ArrayList<>();
        StringBuilder courant = new StringBuilder();
        for (int i = 0; i < ligne.length(); i++) {
            char ch = ligne.charAt(i);
            if (ch == '\\') {
                if (i + 1 >= ligne.length()) {
                    throw new IllegalArgumentException("Échappement incomplet en fin de ligne");
                }
                char suivant = ligne.charAt(++i);
                switch (suivant) {
                    case '\\' -> courant.append('\\');
                    case '|'  -> courant.append('|');
                    case 'n'  -> courant.append('\n');
                    case 'r'  -> courant.append('\r');
                    default   -> throw new IllegalArgumentException("Échappement inconnu : \\" + suivant);
                }
            } else if (ch == SEPARATEUR) {
                champs.add(courant.toString());
                courant.setLength(0);
            } else {
                courant.append(ch);
            }
        }
        champs.add(courant.toString());
        return champs;
    }
}
