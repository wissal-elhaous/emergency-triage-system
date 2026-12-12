package com.urgences.web;

import com.urgences.serveur.ProcesseurCommandes;

/** Une session de navigateur : son jeton (dans un cookie) et son processeur de commandes. */
final class SessionWeb {

    final String jeton;
    final ProcesseurCommandes processeur;
    private volatile long derniereActivite = System.currentTimeMillis();

    SessionWeb(String jeton, ProcesseurCommandes processeur) {
        this.jeton = jeton;
        this.processeur = processeur;
    }

    void toucher() {
        derniereActivite = System.currentTimeMillis();
    }

    boolean expiree(long delaiMs) {
        return System.currentTimeMillis() - derniereActivite > delaiMs;
    }

    boolean connectee() {
        return processeur.utilisateur() != null;
    }
}
