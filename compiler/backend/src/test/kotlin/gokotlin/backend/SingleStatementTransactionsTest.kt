package gokotlin.backend

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** P-407: the SQL text test of the single-statement transaction warning (golden `sql_transaction_single_statement` has the IR cases). */
class SingleStatementTransactionsTest {
    @Test
    fun `one statement, also with a trailing semicolon and white space`() {
        assertTrue(SingleStatementTransactions.isOneStatement("SELECT count(*) FROM t"))
        assertTrue(SingleStatementTransactions.isOneStatement("DELETE FROM t;"))
        assertTrue(SingleStatementTransactions.isOneStatement("DELETE FROM t ; \n ;\t"))
        assertTrue(SingleStatementTransactions.isOneStatement("  UPDATE t\n  SET a = ?\n"))
    }

    @Test
    fun `a semicolon before the end may start a second statement, also in a quote or a comment`() {
        assertFalse(SingleStatementTransactions.isOneStatement("INSERT INTO t VALUES (1); INSERT INTO t VALUES (2)"))
        assertFalse(SingleStatementTransactions.isOneStatement("INSERT INTO t VALUES ('a;b')"))
        assertFalse(SingleStatementTransactions.isOneStatement("SELECT 1 -- x; y"))
    }

    @Test
    fun `an empty text is no statement`() {
        assertFalse(SingleStatementTransactions.isOneStatement(""))
        assertFalse(SingleStatementTransactions.isOneStatement(" ; ;"))
    }
}
