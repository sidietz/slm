package de.oberamsystems.slm.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import static org.junit.jupiter.api.Assertions.*;

public class WorkingSessionTest {

	@Test
	public void testFreelanceSessionGettersAndSetters() {
		FreelanceSession fs = new FreelanceSession();
		Employer employer = new Employer(1L, "Acme Corp");
		fs.setEmployer(employer);
		fs.setProject("Enterprise Cloud");
		fs.setBillable(true);
		fs.setHourlyRate(new BigDecimal("125.50"));
		fs.setTaskCategory("Backend Development");
		fs.setStart(OffsetDateTime.now().minusHours(2));
		fs.setEnd(OffsetDateTime.now());
		fs.prePersist();

		assertNotNull(fs.getId());
		assertEquals(employer, fs.getEmployer());
		assertEquals("Enterprise Cloud", fs.getProject());
		assertTrue(fs.getBillable());
		assertEquals(new BigDecimal("125.50"), fs.getHourlyRate());
		assertEquals("Backend Development", fs.getTaskCategory());
		assertTrue(fs.toString().contains("Enterprise Cloud"));
		assertTrue(fs.toString().contains("Acme Corp"));
	}

	@Test
	public void testWorkingSessionContractBinding() {
		WorkingContract contract = new WorkingContract();
		contract.setTitle("Werkstudent Dev");
		SalaryPeriod period = new SalaryPeriod();
		period.setHourlyRate(new BigDecimal("22.50"));

		WorkingSession ws = new WorkingSession(contract, period, "Backend Sprint", "Development");
		assertEquals(contract, ws.getWorkingContract());
		assertEquals(period, ws.getSalaryPeriod());
		assertEquals("Backend Sprint", ws.getProject());
		assertEquals("Development", ws.getTaskCategory());
		assertTrue(ws.toString().contains("Backend Sprint"));
	}
}
