package org.Cry_Legende.sHAreneTP;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PointsTest {

    @Test
    void unPointDesPremieresVersionsSeLitSansSonMonde() throws Exception {
        String ancien = "tpSound: x\nlocations:\n  '0':\n    ==: org.bukkit.Location\n    world: arene\n    x: -1.5\n    y: 74.0\n";
        YamlConfiguration lu = new YamlConfiguration();
        lu.loadFromString(SHAreneTP.withoutLocationTags(ancien));
        assertEquals("arene", lu.getString("locations.0.world"));
        assertEquals(-1.5, lu.getDouble("locations.0.x"));
        assertEquals("a: 1\n", SHAreneTP.withoutLocationTags("a: 1\n"));
    }
}
