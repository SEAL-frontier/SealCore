package sealmc.swe3tie.sealcore.core.cuboid;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import sealmc.swe3tie.sealcore.core.cuboid.KothSchedule.KothSettings;
import sealmc.swe3tie.sealcore.core.cuboid.KothSchedule.Trigger;
import sealmc.swe3tie.sealcore.core.cuboid.KothSchedule.TriggerType;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KothScheduleTest {

    @Test
    void parsesConfigAndTriggersUpcomingAndStartOncePerSlot() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("enabled", true);
        yaml.set("timezone", "Asia/Ho_Chi_Minh");
        yaml.set("schedule", List.of("0:00", "12:00", "20:00", "bad"));
        yaml.set("announce-minutes", List.of(1, 10, 5, 5, -2));
        yaml.set("capture-seconds", 120);
        yaml.set("grace-seconds", 5);
        yaml.set("max-duration-minutes", 30);
        yaml.set("rewards.money", 75000);
        yaml.set("rewards.shards", 100);
        yaml.set("rewards.commands", List.of("say {PLAYER} won"));

        KothSettings settings = KothSettings.load(yaml);
        assertTrue(settings.enabled());
        assertEquals(ZoneId.of("Asia/Ho_Chi_Minh"), settings.zoneId());
        assertEquals(List.of(LocalTime.of(0, 0), LocalTime.of(12, 0), LocalTime.of(20, 0)), settings.scheduleTimes());
        assertEquals(List.of(10, 5, 1), settings.announceMinutes());
        assertEquals(75000D, settings.moneyReward());
        assertEquals(100D, settings.shardsReward());

        Set<String> fired = new HashSet<>();
        ZoneId vn = settings.zoneId();

        // 11:50 -> 10m warning for 12:00
        Trigger warn10 = KothSchedule.pollTrigger(settings, ZonedDateTime.of(2026, 12, 25, 11, 50, 0, 0, vn), fired);
        assertNotNull(warn10);
        assertEquals(TriggerType.UPCOMING, warn10.type());
        assertEquals(10, warn10.minutesBefore());
        assertEquals("12:00", warn10.formattedTime());
        assertNull(KothSchedule.pollTrigger(settings, ZonedDateTime.of(2026, 12, 25, 11, 50, 30, 0, vn), fired));

        // 11:55 -> 5m warning
        Trigger warn5 = KothSchedule.pollTrigger(settings, ZonedDateTime.of(2026, 12, 25, 11, 55, 0, 0, vn), fired);
        assertNotNull(warn5);
        assertEquals(5, warn5.minutesBefore());

        // 12:00 -> START
        Trigger start = KothSchedule.pollTrigger(settings, ZonedDateTime.of(2026, 12, 25, 12, 0, 5, 0, vn), fired);
        assertNotNull(start);
        assertEquals(TriggerType.START, start.type());
        assertNull(KothSchedule.pollTrigger(settings, ZonedDateTime.of(2026, 12, 25, 12, 0, 40, 0, vn), fired));

        // Midnight wrap: 23:55 -> 5m warning for 00:00 next day
        Trigger midnightWarn = KothSchedule.pollTrigger(settings, ZonedDateTime.of(2026, 12, 25, 23, 55, 0, 0, vn), fired);
        assertNotNull(midnightWarn);
        assertEquals(TriggerType.UPCOMING, midnightWarn.type());
        assertEquals(5, midnightWarn.minutesBefore());
        assertEquals("00:00", midnightWarn.formattedTime());
    }
}
