package com.urgences;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Horloge de test qu'on avance à la main : les tests ne dépendent pas de l'heure réelle. */
public class HorlogeReglable extends Clock {

    private Instant maintenant;

    public HorlogeReglable(LocalDateTime depart) {
        this.maintenant = depart.toInstant(ZoneOffset.UTC);
    }

    public void avancer(int minutes) {
        maintenant = maintenant.plus(Duration.ofMinutes(minutes));
    }

    @Override public ZoneId getZone()               { return ZoneOffset.UTC; }
    @Override public Clock withZone(ZoneId zone)    { return this; }
    @Override public Instant instant()              { return maintenant; }
}
