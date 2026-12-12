package com.urgences.serveur;

import com.urgences.evenement.DiffuseurEvenements;
import com.urgences.service.ServiceAffectation;
import com.urgences.service.ServiceAuthentification;
import com.urgences.service.ServiceDossier;
import com.urgences.service.ServiceJournal;
import com.urgences.service.ServiceStatistiques;
import com.urgences.service.ServiceTriage;

/** Les services dont le serveur a besoin, regroupés pour simplifier les constructeurs. */
public record Services(ServiceTriage triage,
                       ServiceAffectation affectation,
                       ServiceAuthentification authentification,
                       ServiceStatistiques statistiques,
                       ServiceJournal journal,
                       DiffuseurEvenements diffuseur,
                       ServiceDossier dossier) {
}
