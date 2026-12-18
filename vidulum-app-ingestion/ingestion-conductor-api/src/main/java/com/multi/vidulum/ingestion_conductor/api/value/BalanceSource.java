package com.multi.vidulum.ingestion_conductor.api.value;

/** Where the balance being checked against came from. */
public enum BalanceSource {
    /** The statement carried it, so the check costs the owner nothing. */
    FROM_STATEMENT,
    /** The statement did not, so the owner was asked - about the date of the last operation in the file. */
    DECLARED_BY_OWNER
}
