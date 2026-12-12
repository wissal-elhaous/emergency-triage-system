package com.urgences.protocole;

import java.util.List;

/**
 * Requête d'un client : {@code REQ|<numéro>|<COMMANDE>|<arg1>|<arg2>...}.
 * Le numéro, choisi par le client, permet d'associer la réponse à la requête.
 */
public record Requete(long numero, String commande, List<String> arguments) {

    public Requete {
        arguments = List.copyOf(arguments);
    }

    /** @throws IllegalArgumentException si la ligne n'est pas une requête valide */
    public static Requete decoder(String ligne) {
        List<String> champs = Protocole.decouper(ligne);
        if (champs.size() < 3 || !champs.get(0).equals("REQ")) {
            throw new IllegalArgumentException("Une requête doit commencer par REQ|<numéro>|<COMMANDE>");
        }
        long numero;
        try {
            numero = Long.parseLong(champs.get(1));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Numéro de requête invalide : " + champs.get(1));
        }
        return new Requete(numero, champs.get(2).toUpperCase(), champs.subList(3, champs.size()));
    }

    public String encoder() {
        Object[] champs = new Object[3 + arguments.size()];
        champs[0] = "REQ";
        champs[1] = numero;
        champs[2] = commande;
        for (int i = 0; i < arguments.size(); i++) {
            champs[3 + i] = arguments.get(i);
        }
        return Protocole.joindre(champs);
    }

    /** Vérifie le nombre d'arguments. */
    public void exigerArguments(int nombre) {
        if (arguments.size() != nombre) {
            throw new IllegalArgumentException(commande + " attend " + nombre
                    + " argument(s), reçu " + arguments.size());
        }
    }

    public String argument(int i) {
        return arguments.get(i);
    }

    /** Argument vide = valeur absente. */
    public String argumentOuNull(int i) {
        String a = arguments.get(i);
        return a.isEmpty() ? null : a;
    }

    public long argumentLong(int i) {
        try {
            return Long.parseLong(arguments.get(i));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Nombre attendu en argument " + (i + 1) + " : " + arguments.get(i));
        }
    }
}
