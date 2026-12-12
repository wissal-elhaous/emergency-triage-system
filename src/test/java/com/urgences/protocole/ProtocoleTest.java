package com.urgences.protocole;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProtocoleTest {

    @Test
    void lesCaracteresSpeciauxFontLAllerRetour() {
        String motif = "douleur | fièvre\\ 39°\ndepuis hier\r";
        String ligne = Protocole.joindre("LIGNE", 7, motif, "fin");
        assertFalse(ligne.contains("\n"), "une seule ligne");
        assertEquals(List.of("LIGNE", "7", motif, "fin"), Protocole.decouper(ligne));
    }

    @Test
    void unChampNullDevientUnChampVide() {
        assertEquals("OK|1||x", Protocole.joindre("OK", 1, null, "x"));
        assertEquals(List.of("OK", "1", "", "x"), Protocole.decouper("OK|1||x"));
    }

    @Test
    void unEchappementInvalideEstRefuse() {
        assertThrows(IllegalArgumentException.class, () -> Protocole.decouper("a\\x"));
        assertThrows(IllegalArgumentException.class, () -> Protocole.decouper("a\\"));
    }

    @Test
    void uneRequeteEstDecodee() {
        Requete r = Requete.decoder("REQ|12|trier|42|2");
        assertEquals(12, r.numero());
        assertEquals("TRIER", r.commande());
        assertEquals(List.of("42", "2"), r.arguments());
        assertEquals(42, r.argumentLong(0));
    }

    @Test
    void uneRequeteSEncodeEtSeDecode() {
        Requete r = new Requete(3, "ARRIVEE", List.of("DUPONT", "Marie", "", "F", "chute | entorse"));
        assertEquals(r, Requete.decoder(r.encoder()));
    }

    @Test
    void lesRequetesMalFormeesSontRefusees() {
        assertThrows(IllegalArgumentException.class, () -> Requete.decoder("BONJOUR"));
        assertThrows(IllegalArgumentException.class, () -> Requete.decoder("REQ|abc|PING"));
        assertThrows(IllegalArgumentException.class, () -> Requete.decoder("REQ|1"));
        Requete r = Requete.decoder("REQ|1|TRIER|abc|2");
        assertThrows(IllegalArgumentException.class, () -> r.argumentLong(0));
        assertThrows(IllegalArgumentException.class, () -> r.exigerArguments(3));
    }
}
