package com.multi.vidulum.ingestion_conductor.api;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.BankAccountId;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.common.Currency;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_canonical.PaymentMethod;
import com.multi.vidulum.ingestion_canonical.TransactionClassification;
import com.multi.vidulum.ingestion_conductor.api.command.ApplyResolutionCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ClassifyGroupsCommand;
import com.multi.vidulum.ingestion_conductor.api.command.CompensateImportCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ConfirmBalanceCommand;
import com.multi.vidulum.ingestion_conductor.api.command.DiscardRowsCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ForgetLearnedCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ImportRowsCommand;
import com.multi.vidulum.ingestion_conductor.api.command.LearnDecisionsCommand;
import com.multi.vidulum.ingestion_conductor.api.command.MarkImportedCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ProvisionCategoriesCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ResolveCategoriesCommand;
import com.multi.vidulum.ingestion_conductor.api.command.ValidateRowsCommand;
import com.multi.vidulum.ingestion_conductor.api.value.BalanceSource;
import com.multi.vidulum.ingestion_conductor.api.value.CategoryPlan;
import com.multi.vidulum.ingestion_conductor.api.value.CategorySnapshot;
import com.multi.vidulum.ingestion_conductor.api.value.ImportedPair;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_conductor.api.value.MappingDirective;
import com.multi.vidulum.ingestion_conductor.api.value.Resolution;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;
import com.multi.vidulum.ingestion_conductor.api.value.TypedCategory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The protocol as text, which is what it actually is once a topic is involved.
 *
 * <p>Two of these pin documented accidents of this repository rather than hypotheticals: a
 * {@code BigDecimal} that came back with a different scale, and a port that lost the time of day and
 * the zone outright - the second of which made one CSV produce different data per deployment.
 */
@DisplayName("Every command and reply survives a round trip as text")
class ProtocolSerialisationTest {

    /**
     * The mapper a broker's serialiser has to match, with the one setting that is <b>not</b> optional.
     *
     * <p><b>{@code ADJUST_DATES_TO_CONTEXT_TIME_ZONE} must be off.</b> Jackson's default is to
     * normalise a {@code ZonedDateTime} to the context zone on the way back, so
     * {@code Europe/Warsaw} returns as {@code Z}: the instant is right and the zone is gone. That is
     * the same loss the ingestion port already suffered once, where the zone was reconstructed with
     * {@code atStartOfDay(ZoneId.systemDefault())} and one CSV therefore produced different data per
     * deployment - near a month boundary, a different month.
     *
     * <p><b>It takes three settings, not one, and that was measured the hard way.</b> Disabling the
     * adjustment alone still returned {@code Z}, because by then the zone was already gone on the way
     * out: with {@code JavaTimeModule} a {@code ZonedDateTime} is written as a timestamp, and even as
     * an ISO string it carries only the offset unless {@code WRITE_DATES_WITH_ZONE_ID} is on. An
     * offset is not a zone - {@code +01:00} is Warsaw in January and wrong in July.
     *
     * <p>{@code USE_BIG_DECIMAL_FOR_FLOATS} is enabled for honesty about untyped reads, but measured
     * here it changes nothing: see {@link #moneyKeepsItsScaleBecauseTheFieldIsTyped}.
     */
    private final ObjectMapper mapper = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .disable(DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .enable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_WITH_ZONE_ID)
            .build();

    @Test
    void moneySurvivesJacksonRoundTrip() throws Exception {
        Money original = Money.of(new BigDecimal("1234.50"), "PLN");

        Money roundTripped = mapper.readValue(mapper.writeValueAsString(original), Money.class);

        assertThat(roundTripped).isEqualTo(original);
        assertThat(roundTripped.getAmount()).isEqualTo(new BigDecimal("1234.50"));
    }

    /**
     * Why {@code Money}'s scale is safe, and it is not the reason first assumed.
     *
     * <p>The guess was that {@code USE_BIG_DECIMAL_FOR_FLOATS} is what saves it. Measured: a mapper
     * without that feature round-trips {@code 1234.50} just as exactly. The feature governs reads into
     * an <b>untyped</b> target ({@code Object}, {@code Map}); {@code Money.amount} is declared
     * {@code BigDecimal}, so Jackson parses the number straight into one and the scale never passes
     * through a {@code double}.
     *
     * <p>Kept as a test rather than deleted, because the distinction is the actionable part: anything
     * that reads this protocol into a map - a generic consumer, a log pipeline, a DLQ inspector -
     * <b>does</b> need the feature, and anything reading it into these records does not.
     */
    @Test
    void moneyKeepsItsScaleBecauseTheFieldIsTyped() throws Exception {
        ObjectMapper withoutTheFeature = JsonMapper.builder().addModule(new JavaTimeModule()).build();
        Money original = Money.of(new BigDecimal("1234.50"), "PLN");

        Money typed = withoutTheFeature.readValue(
                withoutTheFeature.writeValueAsString(original), Money.class);
        Object untyped = withoutTheFeature.readValue(
                withoutTheFeature.writeValueAsString(original), java.util.Map.class);

        assertThat(typed.getAmount()).isEqualTo(new BigDecimal("1234.50"));
        assertThat(((java.util.Map<?, ?>) untyped).get("amount")).isInstanceOf(Double.class);
    }

    @Test
    void zonedDateTimeKeepsZoneAndTimeThroughRoundTrip() throws Exception {
        ZonedDateTime original = ZonedDateTime.parse("2023-01-13T14:32:00+01:00[Europe/Warsaw]");

        ZonedDateTime roundTripped = mapper.readValue(
                mapper.writeValueAsString(original), ZonedDateTime.class);

        assertThat(roundTripped.toInstant()).isEqualTo(original.toInstant());
        assertThat(roundTripped.getZone()).isEqualTo(original.getZone());
        assertThat(roundTripped.toLocalTime()).isEqualTo(original.toLocalTime());
    }

    @ParameterizedTest
    @MethodSource("everyCommand")
    void everyCommandSurvivesRoundTrip(StepCommand command) throws Exception {
        String json = mapper.writeValueAsString(command);

        StepCommand roundTripped = (StepCommand) mapper.readValue(json, command.getClass());

        assertThat(roundTripped).usingRecursiveComparison().isEqualTo(command);
        assertThat(roundTripped.step()).isEqualTo(command.step());
    }

    @Test
    void aReplySurvivesRoundTripWithItsOutcome() throws Exception {
        StepReply original = StepReply.succeeded("S1", "step-1", IngestionStep.MARK_IMPORTED, "c1",
                new ImportMarked(381), java.time.Instant.parse("2026-01-15T10:00:00Z"));

        String json = mapper.writeValueAsString(original);
        StepReply roundTripped = mapper.readValue(json, StepReply.class);

        assertThat(roundTripped).usingRecursiveComparison().isEqualTo(original);
    }

    static Stream<StepCommand> everyCommand() {
        CashFlowId cashFlowId = CashFlowId.of("CF10000001");
        GroupKey key = GroupKey.ofMerchant("ŻABKA", "Zakupy kartą", Type.OUTFLOW);
        CategoryName rozrywka = new CategoryName("Rozrywka");
        CategoryName subskrypcje = new CategoryName("Subskrypcje");
        CategorySnapshot snapshot = CategorySnapshot.of(
                Set.of(new TypedCategory(rozrywka, Type.OUTFLOW)));
        Resolution resolution = new Resolution(subskrypcje, rozrywka, Type.OUTFLOW,
                ResolutionSource.USER, 100, false, "owner said so");

        return Stream.of(
                new ValidateRowsCommand("S1", "c1", 1, cashFlowId, UserId.of("U10000001"),
                        new BankAccountId("PL61109010140000071219812874"), Currency.of("PLN"),
                        OwnedAccounts.of(List.of("PL61109010140000071219812874")), 0, 1, List.of(sampleRow())),
                new ResolveCategoriesCommand("S1", "c2", 1, cashFlowId, 1, List.of(), snapshot, List.of()),
                new ClassifyGroupsCommand("S1", "c3", 1, cashFlowId, "pl", List.of(key), snapshot),
                new LearnDecisionsCommand("S1", "c4", 1, cashFlowId,
                        List.of(new MappingDirective(key, "Zakupy kartą", "ŻABKA", subskrypcje,
                                rozrywka, Type.OUTFLOW, 100, true))),
                new ApplyResolutionCommand("S1", "c5", 1, Map.of(key, resolution)),
                new ProvisionCategoriesCommand("S1", "c6", 1, cashFlowId,
                        CategoryPlan.empty().plus(rozrywka, null, Type.OUTFLOW)
                                .plus(subskrypcje, rozrywka, Type.OUTFLOW)),
                new ImportRowsCommand("S1", "c7", 1, cashFlowId, 100, 50),
                new MarkImportedCommand("S1", "c8", 1,
                        List.of(new ImportedPair("r1", "FBC075", CashChangeId.of("CC1000000001")))),
                new ConfirmBalanceCommand("S1", "c9", 1, cashFlowId, LocalDate.parse("2025-12-31"),
                        Money.of(new BigDecimal("76047.25"), "PLN"), BalanceSource.FROM_STATEMENT, false),
                new CompensateImportCommand("S1", "c10", 1, cashFlowId,
                        List.of(CashChangeId.of("CC1000000001")),
                        List.of(new TypedCategory(subskrypcje, Type.OUTFLOW))),
                new ForgetLearnedCommand("S1", "c11", 1, cashFlowId, List.of("p1"), List.of("m1")),
                new DiscardRowsCommand("S1", "c12", 1));
    }

    private static CanonicalRow sampleRow() {
        return new CanonicalRow("FBC0750C18A28987", "ŻABKA POLSKA 4521", "ŻABKA, WARSZAWA",
                "Zakupy kartą", new BigDecimal("21.99"), "PLN", Type.OUTFLOW,
                LocalDate.parse("2025-12-31"), LocalDate.parse("2025-12-31"),
                "PL93187010452083105656550001", null, "ŻABKA", 0.92, PaymentMethod.CARD,
                TransactionClassification.MERCHANT, "retail purchase", "Warszawa");
    }

    @Test
    void everyFailureCarriesAnErrorCode() {
        assertThat(ErrorCode.INGESTION_STEP_FAILED).isNotNull();
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> new Failure(null, "boom", true, IngestionStep.IMPORT))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("ErrorCode");
    }
}
