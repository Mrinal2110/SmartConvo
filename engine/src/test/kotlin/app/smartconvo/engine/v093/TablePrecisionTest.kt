package app.smartconvo.engine.v093

import app.smartconvo.engine.Outcome
import app.smartconvo.engine.extract.Importer
import app.smartconvo.engine.library.InMemoryStore
import app.smartconvo.engine.library.Library
import app.smartconvo.engine.qa.AnswerEngine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A spreadsheet question names one row: answer the asked column, or say the sheet has no such column. Never a neighbour. */
class TablePrecisionTest {
    private fun engine(name: String, csv: String): AnswerEngine {
        val lib = Library("t", InMemoryStore())
        lib.add(Importer.extract(name, csv.toByteArray(), null))
        return AnswerEngine(lib, { java.time.LocalDate.of(2026, 12, 6) })
    }

    private val payroll = "Employee,Department,Basic Pay,HRA,Bonus\nKiran Rao,Sales,42000,8400,5000\nMeena Iyer,Finance,56000,11200,7000\nArjun Das,Sales,38000,7600,0\n"
    private val rent = "Flat,Tenant,Monthly Rent,Deposit,Due Day\nA-101,Sharma,18000,54000,5\nB-201,Fernandes,16500,49500,10\nB-202,Qureshi,24000,72000,7\n"

    @Test fun `a column the sheet does not have is declined`() {
        val a = engine("Payroll.csv", payroll).ask("What is Meena Iyer's provident fund?")
        assertEquals(Outcome.MISSING, a.outcome, a.display)
        val b = engine("Rent.csv", rent).ask("What is Sharma's parking fee?")
        assertEquals(Outcome.MISSING, b.outcome, b.display)
    }

    @Test fun `a row named through another unique column still reads the asked cell`() {
        assertTrue(engine("Rent.csv", rent).ask("How much deposit did Qureshi pay?").display.contains("72,000"))
        assertTrue(engine("Rent.csv", rent).ask("On which day is rent due for Fernandes?").display.contains("10"))
    }

    @Test fun `an abbreviated column is found when the question is spelled out`() {
        assertTrue(engine("Payroll.csv", payroll).ask("What is Kiran Rao's HRA?").display.contains("8,400"))
    }

    @Test fun `a code or a name the sheet does not have is never answered from another row`() {
        assertEquals(Outcome.MISSING, engine("Rent.csv", rent).ask("What is the maintenance charge for A-101?").outcome)
        assertEquals(Outcome.MISSING, engine("Payroll.csv", payroll).ask("What is Rahul Verma's basic pay?").outcome)
    }
}
