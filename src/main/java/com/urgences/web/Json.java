package com.urgences.web;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSON écrit à la main, sans bibliothèque : un encodeur et un petit analyseur
 * « à descente récursive » (une méthode par règle de la grammaire JSON).
 *
 * <p>Types Java correspondants : objet ↔ {@code Map<String, Object>}, tableau ↔ {@code List<Object>},
 * chaîne ↔ {@code String}, nombre ↔ {@code Long} ou {@code Double}, booléen, {@code null}.</p>
 */
public final class Json {

    private Json() { }

    // ------------------------------------------------------------------
    // Encodage
    // ------------------------------------------------------------------

    public static String ecrire(Object valeur) {
        StringBuilder sb = new StringBuilder();
        ecrire(valeur, sb);
        return sb.toString();
    }

    private static void ecrire(Object v, StringBuilder sb) {
        if (v == null) {
            sb.append("null");
        } else if (v instanceof String s) {
            chaine(s, sb);
        } else if (v instanceof Number || v instanceof Boolean) {
            sb.append(v);
        } else if (v instanceof Map<?, ?> m) {
            sb.append('{');
            boolean premier = true;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!premier) {
                    sb.append(',');
                }
                premier = false;
                chaine(String.valueOf(e.getKey()), sb);
                sb.append(':');
                ecrire(e.getValue(), sb);
            }
            sb.append('}');
        } else if (v instanceof Iterable<?> it) {
            sb.append('[');
            boolean premier = true;
            for (Object o : it) {
                if (!premier) {
                    sb.append(',');
                }
                premier = false;
                ecrire(o, sb);
            }
            sb.append(']');
        } else {
            chaine(v.toString(), sb);        // énumérations et autres : leur texte
        }
    }

    private static void chaine(String s, StringBuilder sb) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"'  -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                // « < » échappé : une chaîne JSON ne peut jamais fermer une balise <script>
                case '<'  -> sb.append("\\u003c");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
    }

    // ------------------------------------------------------------------
    // Analyse
    // ------------------------------------------------------------------

    /** @throws IllegalArgumentException si le texte n'est pas du JSON valide */
    public static Object lire(String texte) {
        Analyseur a = new Analyseur(texte);
        Object v = a.valeur();
        a.espaces();
        if (a.pos != texte.length()) {
            throw a.erreur("Contenu inattendu après la valeur");
        }
        return v;
    }

    private static final class Analyseur {
        private static final int PROFONDEUR_MAX = 32;
        private final String t;
        private int pos;
        private int profondeur;

        Analyseur(String t) {
            this.t = t;
        }

        Object valeur() {
            espaces();
            if (pos >= t.length()) {
                throw erreur("Fin inattendue");
            }
            char c = t.charAt(pos);
            return switch (c) {
                case '{' -> objet();
                case '[' -> tableau();
                case '"' -> chaine();
                case 't' -> mot("true", Boolean.TRUE);
                case 'f' -> mot("false", Boolean.FALSE);
                case 'n' -> mot("null", null);
                default -> {
                    if (c == '-' || Character.isDigit(c)) {
                        yield nombre();
                    }
                    throw erreur("Caractère inattendu « " + c + " »");
                }
            };
        }

        private Map<String, Object> objet() {
            entrer();
            Map<String, Object> m = new LinkedHashMap<>();
            pos++;                                   // {
            espaces();
            if (suivant('}')) {
                sortir();
                return m;
            }
            do {
                espaces();
                if (pos >= t.length() || t.charAt(pos) != '"') {
                    throw erreur("Nom de propriété attendu");
                }
                String cle = chaine();
                espaces();
                attendre(':');
                m.put(cle, valeur());
                espaces();
            } while (suivant(','));
            attendre('}');
            sortir();
            return m;
        }

        private List<Object> tableau() {
            entrer();
            List<Object> l = new ArrayList<>();
            pos++;                                   // [
            espaces();
            if (suivant(']')) {
                sortir();
                return l;
            }
            do {
                l.add(valeur());
                espaces();
            } while (suivant(','));
            attendre(']');
            sortir();
            return l;
        }

        private String chaine() {
            pos++;                                   // "
            StringBuilder sb = new StringBuilder();
            while (pos < t.length()) {
                char c = t.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (pos >= t.length()) {
                        break;
                    }
                    char e = t.charAt(pos++);
                    switch (e) {
                        case '"' -> sb.append('"');
                        case '\\' -> sb.append('\\');
                        case '/' -> sb.append('/');
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            if (pos + 4 > t.length()) {
                                throw erreur("Séquence \\u incomplète");
                            }
                            sb.append((char) Integer.parseInt(t.substring(pos, pos + 4), 16));
                            pos += 4;
                        }
                        default -> throw erreur("Échappement inconnu \\" + e);
                    }
                } else if (c < 0x20) {
                    throw erreur("Caractère de contrôle dans une chaîne");
                } else {
                    sb.append(c);
                }
            }
            throw erreur("Chaîne non terminée");
        }

        private Number nombre() {
            int debut = pos;
            if (t.charAt(pos) == '-') {
                pos++;
            }
            boolean decimal = false;
            while (pos < t.length()) {
                char c = t.charAt(pos);
                if (Character.isDigit(c)) {
                    pos++;
                } else if (c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') {
                    decimal = true;
                    pos++;
                } else {
                    break;
                }
            }
            String s = t.substring(debut, pos);
            try {
                // Pas d'opérateur ternaire ici : « decimal ? Double : Long » convertirait le Long
                // en double (promotion numérique), et 2 deviendrait 2.0.
                if (decimal) {
                    return Double.parseDouble(s);
                }
                return Long.parseLong(s);
            } catch (NumberFormatException e) {
                throw erreur("Nombre invalide : " + s);
            }
        }

        private Object mot(String mot, Object valeur) {
            if (!t.startsWith(mot, pos)) {
                throw erreur("Mot inconnu");
            }
            pos += mot.length();
            return valeur;
        }

        void espaces() {
            while (pos < t.length() && Character.isWhitespace(t.charAt(pos))) {
                pos++;
            }
        }

        private boolean suivant(char c) {
            if (pos < t.length() && t.charAt(pos) == c) {
                pos++;
                return true;
            }
            return false;
        }

        private void attendre(char c) {
            espaces();
            if (!suivant(c)) {
                throw erreur("« " + c + " » attendu");
            }
        }

        private void entrer() {
            if (++profondeur > PROFONDEUR_MAX) {
                throw erreur("JSON trop imbriqué");
            }
        }

        private void sortir() {
            profondeur--;
        }

        IllegalArgumentException erreur(String message) {
            return new IllegalArgumentException("JSON invalide (position " + pos + ") : " + message);
        }
    }
}
