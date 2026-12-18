package com.multi.vidulum.ingestion_conductor.infrastructure;

import com.multi.vidulum.ingestion_conductor.domain.IngestionSessionEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.query.Query;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * What the storage shape promises, checked where it can be checked cheaply.
 *
 * <p>Whether an index actually exists in the database is a question only a running Mongo can answer,
 * and it belongs to task T8 - an annotation proves nothing, as this codebase learned when 28 of them
 * were decoration until index creation was switched on. What <i>can</i> be settled here is that the
 * annotations are present at all, and that the cleaner empties rather than drops.
 */
@DisplayName("The session document is versioned and its cleaner empties rather than drops")
class IngestionSessionStorageTest {

    /**
     * Optimistic locking, because two replies can land at once.
     *
     * <p>A save is then a conditional update and the loser gets a conflict instead of overwriting in
     * silence - the arrangement {@code CashFlowEntity} already has and the other aggregates still do
     * not (task F57 on the other board).
     */
    @Test
    void shouldCarryAVersionForOptimisticLocking() {
        Field version = fieldNamed("version");

        assertThat(version.isAnnotationPresent(Version.class)).isTrue();
        assertThat(IngestionSessionEntity.class.isAnnotationPresent(Document.class)).isTrue();
        assertThat(IngestionSessionEntity.class.getAnnotation(Document.class).value())
                .isEqualTo("ingestion_sessions");
        assertThat(fieldNamed("sessionId").isAnnotationPresent(Id.class)).isTrue();
    }

    /** The four fields anything looks a session up by. */
    @Test
    void shouldIndexEveryFieldSomethingLooksUpBy() {
        assertThat(List.of("cashFlowId", "ownerId", "canonicalCsvSha256", "phase"))
                .allSatisfy(name -> assertThat(fieldNamed(name).isAnnotationPresent(Indexed.class))
                        .withFailMessage("%s is queried but not indexed", name)
                        .isTrue());
    }

    /**
     * {@code remove}, never {@code dropCollection}.
     *
     * <p>Dropping takes the indexes with it, and the cleaners run moments after startup created them
     * from the annotations - so every index lived for a fraction of a second and the first write
     * recreated the collection bare. A test on the call, because that is where the mistake is made.
     */
    @Test
    void shouldEmptyTheCollectionWithoutDroppingIt() {
        MongoTemplate mongoTemplate = mock(MongoTemplate.class);

        new IngestionSessionDataCleaner().clean(mongoTemplate);

        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate).remove(query.capture(), eq(IngestionSessionEntity.class));
        verify(mongoTemplate, never()).dropCollection(any(Class.class));
        verify(mongoTemplate, never()).dropCollection(any(String.class));
        assertThat(query.getValue().getQueryObject())
                .withFailMessage("the cleaner must empty everything, not a subset")
                .isEmpty();
    }

    private static Field fieldNamed(String name) {
        return Arrays.stream(IngestionSessionEntity.class.getDeclaredFields())
                .filter(field -> field.getName().equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no field named " + name));
    }
}
