package com.urgences.service;

import com.urgences.modele.NiveauTri;

import java.time.Duration;

/**
 * Statistiques d'une journée pour un niveau de tri.
 *
 * @param nombrePrisEnCharge patients de ce niveau pris en charge par un médecin
 * @param attenteMoyenne     attente moyenne entre l'arrivée et la prise en charge
 * @param tauxRespectDelai   part des patients pris en charge avant leur échéance (0 à 1)
 */
public record StatistiqueNiveau(NiveauTri niveau, int nombrePrisEnCharge,
                                Duration attenteMoyenne, double tauxRespectDelai) {
}
