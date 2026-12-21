package de.oberamsystems.slm.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingBudgetRepository extends JpaRepository<AccountingBudget, UUID> {

	List<AccountingBudget> findByBudgetYearAndBudgetMonthOrderByAccountFullNameAsc(int budgetYear, Integer budgetMonth);

	List<AccountingBudget> findByAccountBookIdAndBudgetYearAndBudgetMonthOrderByAccountFullNameAsc(
			UUID bookId, int budgetYear, Integer budgetMonth);

	List<AccountingBudget> findByBudgetYearAndBudgetMonthIsNullOrderByAccountFullNameAsc(int budgetYear);

	List<AccountingBudget> findByAccountBookIdAndBudgetYearAndBudgetMonthIsNullOrderByAccountFullNameAsc(
			UUID bookId, int budgetYear);

	Optional<AccountingBudget> findByAccountIdAndBudgetYearAndBudgetMonth(UUID accountId, int budgetYear, Integer budgetMonth);

	Optional<AccountingBudget> findByAccountIdAndBudgetYearAndBudgetMonthIsNull(UUID accountId, int budgetYear);
}
