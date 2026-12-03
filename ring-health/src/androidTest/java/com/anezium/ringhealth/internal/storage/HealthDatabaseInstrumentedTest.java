package com.anezium.ringhealth.internal.storage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.room.Room;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import com.anezium.ringhealth.SleepSession;
import com.anezium.ringhealth.internal.protocol.SleepProtocol;

import java.util.List;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;

@RunWith(AndroidJUnit4.class)
public class HealthDatabaseInstrumentedTest {
    private HealthDatabase database;
    private HealthDao dao;

    @Before public void setUp() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        database = Room.inMemoryDatabaseBuilder(context, HealthDatabase.class)
                .allowMainThreadQueries().build();
        dao = database.healthDao();
    }

    @After public void tearDown() { database.close(); }

    @Test public void largeBackupRoundTripsAndInvalidTailRollsBackAllBatches() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File directory = Files.createTempDirectory(context.getCacheDir().toPath(), "health-").toFile();
        List<HealthSampleEntity> samples = new ArrayList<>();
        String ring = new String(new char[52_000]).replace('\0', 'R');
        long firstObservedAt = 1_754_068_800_000L;
        for (int i = 0; i < 520; i++) {
            samples.add(HealthSampleEntity.manual(ring, "SPO2", firstObservedAt + i, 98.0, 98));
        }
        dao.insertSamples(samples);
        HealthBackupStore store = new HealthBackupStore(database);
        File backup = new File(directory, store.exportTo(directory).fileName);
        try {
            assertTrue(backup.length() > 25L * 1024 * 1024);
            database.clearAllTables();
            assertEquals(520, store.importLatest(directory).sampleCount);
            HealthSampleEntity latest = dao.latest("SPO2");
            assertEquals(98.0, latest.value, 0.0);
            assertEquals(firstObservedAt + 519, latest.observedAtEpochMs);

            database.clearAllTables();
            Files.write(backup.toPath(), new byte[]{'x'}, StandardOpenOption.APPEND);
            assertThrows(RuntimeException.class, () -> store.importLatest(directory));
            assertTrue(dao.recentSamples(1).isEmpty());
        } finally {
            backup.delete();
            directory.delete();
        }
    }

    @Test public void repeatedHistorySyncIsIdempotentButManualSourceRemainsDistinct() {
        long observedAt = 1_754_068_800_000L;
        HealthSampleEntity interval = HealthSampleEntity.interval("R08_B902", "SPO2",
                observedAt, 98.0, 0, 30);
        HealthSampleEntity duplicate = HealthSampleEntity.interval("R08_B902", "SPO2",
                observedAt, 98.0, 0, 30);
        HealthSampleEntity manual = HealthSampleEntity.manual("R08_B902", "SPO2",
                observedAt, 99.0, 99);

        dao.insertSample(interval);
        dao.insertSample(duplicate);
        dao.insertSample(manual);

        assertEquals(2, dao.recentSamples(10).size());
        assertEquals(2, dao.allSamples().size());
    }

    @Test public void repeatedSleepSyncIsIdempotent() {
        SleepProtocol.DecodedSession decoded = new SleepProtocol.DecodedSession(
                SleepSession.Kind.NIGHT, 0, 1_754_068_800_000L, 1_754_097_600_000L,
                420, 220, 120, 80, 20, List.of(), List.of());
        SleepSessionEntity first = SleepSessionEntity.from("R08_B902", decoded);
        SleepSessionEntity duplicate = SleepSessionEntity.from("R08_B902", decoded);

        dao.insertSleepSessions(List.of(first));
        dao.insertSleepSessions(List.of(duplicate));

        assertEquals(1, dao.recentSleepSessions(10).size());
    }

    @Test public void newerStepTotalReplacesTheSameLocalDay() {
        StepDayEntity first = new StepDayEntity();
        first.ringId = "R08_B902";
        first.localDate = "2026-08-02";
        first.steps = 1_234;
        first.updatedAtEpochMs = 1L;
        StepDayEntity newer = new StepDayEntity();
        newer.ringId = "R08_B902";
        newer.localDate = "2026-08-02";
        newer.steps = 5_678;
        newer.updatedAtEpochMs = 2L;

        dao.upsertStepDay(first);
        dao.upsertStepDay(newer);

        assertEquals(1, dao.recentStepDays(30).size());
        assertEquals(5_678, dao.stepDay("2026-08-02").steps);
    }
}
