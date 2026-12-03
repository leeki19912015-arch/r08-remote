package com.anezium.ringhealth.internal.storage;

import com.anezium.ringhealth.HealthBackupResult;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/** Versioned sensor backups with bounded memory and all-or-nothing restore. */
public final class HealthBackupStore {
    private static final int BATCH_SIZE = 512;
    private final HealthDatabase database;
    private final HealthDao dao;

    public HealthBackupStore(HealthDatabase database) {
        this.database = database;
        dao = database.healthDao();
    }

    public HealthBackupResult exportTo(File directory) {
        return database.runInTransaction(() -> {
            ExportSamples samples = new ExportSamples();
            try {
                File file = HealthBackupCodec.writeSamples(directory, () -> samples, System.currentTimeMillis());
                return HealthBackupResult.success("Exported " + samples.count + " samples",
                        file.getName(), samples.count);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        });
    }

    public HealthBackupResult importLatest(File directory) {
        File file = HealthBackupCodec.newest(directory);
        if (file == null) return HealthBackupResult.error("No timestamped backup found");
        return database.runInTransaction(() -> {
            List<HealthSampleEntity> batch = new ArrayList<>(BATCH_SIZE);
            int[] counts = new int[2];
            try {
                HealthBackupCodec.readSamples(file, sample -> {
                    counts[0]++;
                    batch.add(sample);
                    if (batch.size() == BATCH_SIZE) counts[1] += insert(batch);
                });
                if (!batch.isEmpty()) counts[1] += insert(batch);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
            return HealthBackupResult.success("Imported " + counts[1] + " new of " + counts[0]
                    + " samples", file.getName(), counts[1]);
        });
    }

    private int insert(List<HealthSampleEntity> batch) {
        int inserted = 0;
        for (long id : dao.insertSamples(batch)) if (id != -1L) inserted++;
        batch.clear();
        return inserted;
    }

    private final class ExportSamples implements Iterator<HealthSampleEntity> {
        private Iterator<HealthSampleEntity> page = Collections.emptyIterator();
        private boolean exhausted;
        private long lastId;
        private int count;

        @Override public boolean hasNext() {
            if (!page.hasNext() && !exhausted) {
                List<HealthSampleEntity> next = dao.backupPage(lastId, BATCH_SIZE);
                page = next.iterator();
                exhausted = next.size() < BATCH_SIZE;
            }
            return page.hasNext();
        }

        @Override public HealthSampleEntity next() {
            if (!hasNext()) throw new java.util.NoSuchElementException();
            HealthSampleEntity sample = page.next();
            lastId = sample.id;
            count++;
            return sample;
        }
    }
}
