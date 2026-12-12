package com.urgences.service;

import com.urgences.HorlogeReglable;
import com.urgences.dao.BaseDeDonnees;
import com.urgences.dao.UtilisateurDao;
import com.urgences.evenement.DiffuseurEvenements;
import com.urgences.evenement.Evenement;
import com.urgences.modele.Infirmier;
import com.urgences.modele.Medecin;
import com.urgences.modele.Passage;
import com.urgences.modele.Patient;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static com.urgences.Fabrique.T0;
import static com.urgences.Fabrique.nouvelleBase;

/** Une base neuve, les services branchés, deux médecins et une infirmière enregistrés. */
class ContexteService {

    final BaseDeDonnees bdd;
    final HorlogeReglable horloge = new HorlogeReglable(T0);
    final DiffuseurEvenements diffuseur = new DiffuseurEvenements();
    final List<Evenement> evenements = new CopyOnWriteArrayList<>();
    final ServiceTriage triage;
    final ServiceAffectation affectation;
    final Infirmier ioa = new Infirmier(0, "ioa", "h", "s", "MARTIN", "Sophie", true);
    final Medecin medecin = new Medecin(0, "doc", "h", "s", "BENALI", "Karim", true);
    final Medecin medecin2 = new Medecin(0, "doc2", "h", "s", "NAJI", "Salma", true);

    ContexteService(Path dossier) throws SQLException {
        bdd = nouvelleBase(dossier);
        UtilisateurDao dao = new UtilisateurDao();
        bdd.transaction(c -> {
            dao.inserer(c, ioa);
            dao.inserer(c, medecin);
            dao.inserer(c, medecin2);
            return null;
        });
        diffuseur.abonner(evenements::add);
        triage = new ServiceTriage(bdd, diffuseur, horloge);
        affectation = new ServiceAffectation(bdd, triage, diffuseur, horloge);
    }

    Passage arrivee(String nom) throws SQLException {
        return triage.enregistrerArrivee(new Patient(0, nom, "Test", null, null, null), "motif", ioa);
    }
}
