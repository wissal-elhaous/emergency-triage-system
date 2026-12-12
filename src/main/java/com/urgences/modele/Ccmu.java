package com.urgences.modele;

/**
 * Classification clinique des malades des urgences.
 * Attribuée par le médecin après son examen : elle ne sert pas à l'ordre de passage.
 */
public enum Ccmu {
    UN("1", "État stable, aucun acte complémentaire"),
    DEUX("2", "État stable, actes complémentaires au service"),
    TROIS("3", "État susceptible de s'aggraver, sans risque vital"),
    QUATRE("4", "Pronostic vital engagé, sans réanimation"),
    CINQ("5", "Pronostic vital engagé, réanimation"),
    P("P", "Problème psychologique ou psychiatrique dominant"),
    D("D", "Décédé à l'arrivée");

    private final String code;
    private final String description;

    Ccmu(String code, String description) {
        this.code = code;
        this.description = description;
    }

    public String getCode()        { return code; }
    public String getDescription() { return description; }

    /** Retrouve la classe à partir de son code ('1' à '5', 'P' ou 'D'), tel que stocké en base. */
    public static Ccmu depuisCode(String code) {
        for (Ccmu c : values()) {
            if (c.code.equals(code)) {
                return c;
            }
        }
        throw new IllegalArgumentException("Code CCMU inconnu : " + code);
    }
}
