package com.urgences.modele;

import java.time.LocalDateTime;

/** Une ligne du journal des actions. {@code utilisateurId} est null pour une action du système. */
public record EntreeJournal(long id, LocalDateTime date, Long utilisateurId,
                            String action, String details) {
}
