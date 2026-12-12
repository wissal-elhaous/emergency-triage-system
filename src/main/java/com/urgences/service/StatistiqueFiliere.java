package com.urgences.service;

import com.urgences.modele.Filiere;

import java.time.Duration;

/**
 * Activité d'une journée pour une filière de soins.
 *
 * @param orientes           patients du jour orientés vers cette filière au tri
 * @param enAttente          patients de cette filière qui attendent encore le médecin
 * @param nombrePrisEnCharge patients de cette filière déjà pris en charge
 * @param attenteMoyenne     attente moyenne entre l'arrivée et la prise en charge
 * @param tauxRespectDelai   part des patients pris en charge avant leur échéance (0 à 1)
 */
public record StatistiqueFiliere(Filiere filiere, int orientes, int enAttente, int nombrePrisEnCharge,
                                 Duration attenteMoyenne, double tauxRespectDelai) {
}
