package com.urgences.web;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class JsonTest {

    @Test
    void encodeLesTypesDeBase() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", true);
        m.put("n", 42);
        m.put("texte", "guillemet \" et \\ et\nligne");
        m.put("vide", null);
        m.put("liste", Arrays.asList(1, "a", null));
        assertEquals("{\"ok\":true,\"n\":42,\"texte\":\"guillemet \\\" et \\\\ et\\nligne\",\"vide\":null,"
                + "\"liste\":[1,\"a\",null]}", Json.ecrire(m));
    }

    @Test
    void neLaissePasPasserDeBaliseHtml() {
        assertEquals("\"\\u003c/script>\"", Json.ecrire("</script>"));
    }

    @Test
    void analyseUneRequete() {
        Object v = Json.lire(" { \"commande\" : \"TRIER\", \"arguments\": [\"42\", 2, null, true, -1.5e2] } ");
        Map<?, ?> m = (Map<?, ?>) v;
        assertEquals("TRIER", m.get("commande"));
        assertEquals(Arrays.asList("42", 2L, null, true, -150.0), m.get("arguments"));
    }

    @Test
    void lAllerRetourConserveLesCaracteresSpeciaux() {
        String s = "Brûlure | avant-bras \"gauche\"\n\t😀 <b>";
        assertEquals(s, Json.lire(Json.ecrire(s)));
        assertEquals(List.of(), Json.lire("[]"));
        assertEquals(Map.of(), Json.lire("{}"));
    }

    @Test
    void refuseLeJsonInvalide() {
        for (String faux : new String[]{"", "{", "{\"a\" 1}", "[1,]", "\"non fermé", "tru", "{} x", "[01a]"}) {
            assertThrows(IllegalArgumentException.class, () -> Json.lire(faux), faux);
        }
    }

    @Test
    void refuseUneImbricationExcessive() {
        assertThrows(IllegalArgumentException.class, () -> Json.lire("[".repeat(100) + "]".repeat(100)));
    }
}
