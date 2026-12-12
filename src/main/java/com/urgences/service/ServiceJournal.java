package com.urgences.service;

import com.urgences.dao.BaseDeDonnees;
import com.urgences.dao.JournalDao;
import com.urgences.modele.EntreeJournal;

import java.sql.SQLException;
import java.util.List;

/** Consultation du journal des actions (réservée à l'administrateur). */
public class ServiceJournal {

    public static final int MAX_LIGNES = 500;

    private final BaseDeDonnees bdd;
    private final JournalDao journalDao = new JournalDao();

    public ServiceJournal(BaseDeDonnees bdd) {
        this.bdd = bdd;
    }

    public List<EntreeJournal> dernieres(int n) throws SQLException {
        int limite = Math.max(1, Math.min(n, MAX_LIGNES));
        return bdd.lire(c -> journalDao.dernieres(c, limite));
    }
}
