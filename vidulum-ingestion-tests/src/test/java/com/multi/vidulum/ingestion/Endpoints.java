package com.multi.vidulum.ingestion;

/**
 * Every URL this module's actors call, in one place.
 *
 * <h2>Why a copy rather than an import</h2>
 *
 * <p>The paths live on the controllers' {@code @RequestMapping}s, in three different Maven artifacts.
 * Reaching for them by import would give this module a compile-time dependency on somebody else's
 * controller class for the sake of a string, and would do it for {@code /cash-flow} and
 * {@code /cash-flow-forecast} - endpoints this family does not own at all. A URL is a <b>text
 * contract</b>, like the topic names and like the canonical CSV header: the right shape is a copy on
 * each side plus something that fails when the two disagree.
 *
 * <p>That something is {@code EndpointsStillExistTest}, which asks the running server for each path and
 * fails on a 404. It is the same rule the family already follows for
 * {@code TransactionClassification}: duplication across a text boundary needs a test, not a module,
 * because the tolerance that makes drift safe is also what makes it silent.
 *
 * <h2>What belongs here</h2>
 *
 * <p>Paths only - the {@code cf=} and {@code ?cashFlowId=} spellings included, since those are exactly
 * the part people get wrong. Request and response <b>bodies</b> are not here: those are typed records
 * the actors import deliberately, because a body that changed shape should break compilation rather
 * than a string comparison.
 */
public final class Endpoints {

    private Endpoints() {
    }

    /** Registration and login. Lives in shared-kernel, so every test module calls the same path. */
    public static final String REGISTER = "/api/v1/auth/register";

    /** The ingestion family's own surface - the only one it owns. */
    public static final class Ingestion {

        private Ingestion() {
        }

        /** {@code POST} a multipart file to start, {@code GET} with {@code ?cashFlowId=} to list. */
        public static final String BASE = "/api/v2/ingestion";

        /** The whole state of one session - the single request every screen renders from. */
        public static String session(String sessionId) {
            return BASE + "/" + sessionId;
        }

        /** A session is its own resource, so the cash flow is a query parameter, not a path segment. */
        public static String ofCashFlow(String cashFlowId) {
            return BASE + "?cashFlowId=" + cashFlowId;
        }

        /** Start, with the cash flow and the policy as query parameters beside the multipart body. */
        public static String start(String cashFlowId, String autonomyLevel) {
            return BASE + "?cashFlowId=" + cashFlowId
                    + (autonomyLevel == null ? "" : "&autonomyLevel=" + autonomyLevel);
        }
    }

    /**
     * The cash flow an ingestion imports into.
     *
     * <p><b>{@code cf=}, not {@code /cf/}.</b> The path-variable-with-an-equals-sign spelling is this
     * repository's convention for {@code /cash-flow} and the single most common way to get a 404 out of
     * it by hand.
     */
    public static final class CashFlow {

        private CashFlow() {
        }

        public static final String BASE = "/cash-flow";

        /** The only kind of cash flow an import can go into: one with historical months. */
        public static final String WITH_HISTORY = BASE + "/with-history";

        public static String one(String cashFlowId) {
            return BASE + "/cf=" + cashFlowId;
        }

        /** Attesting is what takes a cash flow out of SETUP. */
        public static String attestHistoricalImport(String cashFlowId) {
            return one(cashFlowId) + "/attest-historical-import";
        }
    }

    /**
     * The forecast - a separate read model fed by Kafka.
     *
     * <p>Asserting on it is asserting that the events actually travelled, which is the one thing a
     * component test cannot say.
     */
    public static final class Forecast {

        private Forecast() {
        }

        public static final String BASE = "/cash-flow-forecast";

        public static String of(String cashFlowId) {
            return BASE + "/cf=" + cashFlowId;
        }

        public static String monthStatuses(String cashFlowId) {
            return of(cashFlowId) + "/month-statuses";
        }
    }
}
