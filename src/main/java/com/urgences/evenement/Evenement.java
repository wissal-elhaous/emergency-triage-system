package com.urgences.evenement;

import java.time.LocalDateTime;

/**
 * Notification d'un changement. Elle ne transporte que l'essentiel :
 * l'observateur relit ensuite ce dont il a besoin.
 */
public record Evenement(TypeEvenement type, long passageId, LocalDateTime date) {
}
