package org.Cry_Legende.sHAreneTP;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EloignementTest {

    private static Set<Integer> tires(double[] d, int choix) {
        Set<Integer> vus = new HashSet<>();
        Random hasard = new Random(1);
        for (int i = 0; i < 500; i++) {
            vus.add(Eloignement.choisir(d, choix, hasard));
        }
        return vus;
    }

    @Test
    void lesTroisPlusLoin() {
        assertEquals(Set.of(1, 3, 4), tires(new double[] {1, 90, 2, 80, 70, 3}, 3));
        assertEquals(Set.of(1), tires(new double[] {1, 90, 2}, 1));
    }

    @Test
    void personneDonnePurHasard() {
        double inf = Double.POSITIVE_INFINITY;
        assertEquals(Set.of(0, 1, 2, 3, 4), tires(new double[] {inf, inf, inf, inf, inf}, 3));
    }

    @Test
    void moinsDePointsQueDeChoix() {
        assertEquals(Set.of(0, 1), tires(new double[] {5, 6}, 3));
    }
}
