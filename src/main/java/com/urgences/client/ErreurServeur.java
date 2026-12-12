package com.urgences.client;

/** Refus renvoyé par le serveur ({@code ERR|num|CODE|message}). */
public class ErreurServeur extends Exception {

    private static final long serialVersionUID = 1L;
    private final String code;

    public ErreurServeur(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
