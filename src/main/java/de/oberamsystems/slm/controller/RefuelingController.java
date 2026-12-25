package de.oberamsystems.slm.controller;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.model.Car;
import de.oberamsystems.slm.model.CarRepository;
import de.oberamsystems.slm.model.DrivingStyle;
import de.oberamsystems.slm.model.FuelType;
import de.oberamsystems.slm.model.FuelingType;
import de.oberamsystems.slm.model.GasStation;
import de.oberamsystems.slm.model.GasStationRepository;
import de.oberamsystems.slm.model.Refueling;
import de.oberamsystems.slm.model.RefuelingAccountMapping;
import de.oberamsystems.slm.model.RefuelingRepository;
import de.oberamsystems.slm.model.TireType;
import de.oberamsystems.slm.service.RefuelingAccountingService;
import de.oberamsystems.slm.service.SpritmonitorCsvService;

@Controller
public class RefuelingController {

	private static final Logger log = LoggerFactory.getLogger(RefuelingController.class);
	private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd.MM.yyyy");

	private final RefuelingRepository refuelingRepository;
	private final CarRepository carRepository;
	private final GasStationRepository gasStationRepository;
	private final SpritmonitorCsvService spritmonitorCsvService;
	private final RefuelingAccountingService refuelingAccountingService;

	public RefuelingController(RefuelingRepository refuelingRepository,
							   CarRepository carRepository,
							   GasStationRepository gasStationRepository,
							   SpritmonitorCsvService spritmonitorCsvService,
							   RefuelingAccountingService refuelingAccountingService) {
		this.refuelingRepository = refuelingRepository;
		this.carRepository = carRepository;
		this.gasStationRepository = gasStationRepository;
		this.spritmonitorCsvService = spritmonitorCsvService;
		this.refuelingAccountingService = refuelingAccountingService;
	}

	@GetMapping("/refuelings")
	public String listRefuelings(@RequestParam(required = false) @Nullable Long carId, Model model) {
		List<Car> cars = carRepository.findAll(Sort.by(Sort.Direction.ASC, "name"));
		List<Refueling> refuelings = (carId != null)
				? refuelingRepository.findByCarIdOrderByFuelingDateDesc(carId)
				: refuelingRepository.findAllByOrderByFuelingDateDesc();

		BigDecimal totalCostSum = BigDecimal.ZERO;
		BigDecimal totalLitersSum = BigDecimal.ZERO;
		int consumptionCount = 0;
		BigDecimal consumptionSum = BigDecimal.ZERO;
		List<UUID> linkedTxIds = new ArrayList<>();

		for (Refueling r : refuelings) {
			if (r.getTotalCost() != null) {
				totalCostSum = totalCostSum.add(r.getTotalCost());
			}
			if (r.getLiters() != null) {
				totalLitersSum = totalLitersSum.add(r.getLiters());
			}
			if (r.getCalculatedConsumption() != null) {
				consumptionSum = consumptionSum.add(r.getCalculatedConsumption());
				consumptionCount++;
			}
			if (r.getAccountingTransactionId() != null) {
				linkedTxIds.add(r.getAccountingTransactionId());
			}
		}

		BigDecimal averagePricePerLiter = (totalLitersSum.compareTo(BigDecimal.ZERO) > 0)
				? totalCostSum.divide(totalLitersSum, 3, RoundingMode.HALF_UP)
				: BigDecimal.ZERO;

		BigDecimal averageConsumption = (consumptionCount > 0)
				? consumptionSum.divide(BigDecimal.valueOf(consumptionCount), 2, RoundingMode.HALF_UP)
				: BigDecimal.ZERO;

		Map<String, RefuelingAccountMapping> mappings = refuelingAccountingService.getMappingsMap();
		var unlinkedSplits = refuelingAccountingService.findUnlinkedAccountingSplits(null);
		Map<UUID, UUID> fuelAccountByTxId = refuelingAccountingService.findFuelAccountIdsByTxIds(linkedTxIds);

		model.addAttribute("cars", cars);
		model.addAttribute("selectedCarId", carId);
		model.addAttribute("refuelings", refuelings);
		model.addAttribute("totalCostSum", totalCostSum.setScale(2, RoundingMode.HALF_UP));
		model.addAttribute("totalLitersSum", totalLitersSum.setScale(2, RoundingMode.HALF_UP));
		model.addAttribute("averagePricePerLiter", averagePricePerLiter);
		model.addAttribute("averageConsumption", averageConsumption);

		model.addAttribute("stations", gasStationRepository.findAllByOrderByNameAsc());
		model.addAttribute("fuelTypes", FuelType.values());
		model.addAttribute("fuelingTypes", FuelingType.values());
		model.addAttribute("drivingStyles", DrivingStyle.values());
		model.addAttribute("tireTypes", TireType.values());
		model.addAttribute("newRefueling", new Refueling());

		model.addAttribute("refuelingMappings", mappings);
		model.addAttribute("defaultRefuelingMapping", mappings.get(RefuelingAccountMapping.DEFAULT_KEY));
		model.addAttribute("expenseAccounts", refuelingAccountingService.listPostableExpenseAccountsInActiveBook());
		model.addAttribute("paymentAccounts", refuelingAccountingService.listPostablePaymentAccountsInActiveBook());
		model.addAttribute("unlinkedFuelSplits", unlinkedSplits);
		model.addAttribute("fuelAccountByTxId", fuelAccountByTxId);

		return "refuelings";
	}

	@GetMapping("/api/refuelings")
	@ResponseBody
	public ResponseEntity<List<Map<String, Object>>> getRefuelingsApi(@RequestParam(required = false) @Nullable Long carId) {
		List<Refueling> refuelings = (carId != null)
				? refuelingRepository.findByCarIdOrderByFuelingDateAsc(carId)
				: refuelingRepository.findAllByOrderByFuelingDateAsc();

		List<Map<String, Object>> result = new ArrayList<>();
		for (Refueling r : refuelings) {
			Map<String, Object> map = new HashMap<>();
			map.put("id", r.getId() != null ? r.getId().toString() : "");
			map.put("date", r.getFuelingDate() != null ? r.getFuelingDate().format(DATE_FORMATTER) : "");
			map.put("rawDate", r.getFuelingDate() != null ? r.getFuelingDate().toLocalDate().toString() : "");
			map.put("consumption", r.getCalculatedConsumption());
			map.put("bcConsumption", r.getBoardComputerConsumption());
			map.put("tripDistance", r.getTripDistance());
			map.put("costPerLiter", r.getCostPerLiter());
			map.put("totalCost", r.getTotalCost());
			map.put("liters", r.getLiters());
			map.put("stationName", r.getStation() != null ? r.getStation().getName() : (r.getLocation() != null ? r.getLocation() : ""));
			map.put("carName", r.getCar() != null ? r.getCar().getName() : "");
			result.add(map);
		}
		return ResponseEntity.ok(result);
	}

	@PostMapping("/refuelings")
	public String createRefueling(@ModelAttribute Refueling refueling,
								  @RequestParam Long carId,
								  @RequestParam(required = false) @Nullable UUID stationId,
								  @RequestParam(required = false) @Nullable String quickStationName,
								  @RequestParam(defaultValue = "false") boolean bookInAccounting,
								  @RequestParam(required = false) @Nullable UUID paymentAccountId,
								  RedirectAttributes redirectAttributes) {
		Car car = carRepository.findById(carId).orElse(null);
		if (car == null) {
			redirectAttributes.addFlashAttribute("errorMessage", "Selected vehicle not found.");
			return "redirect:/refuelings";
		}

		// Preserve existing accounting linkage when editing an existing refueling
		if (refueling.getId() != null) {
			refuelingRepository.findById(refueling.getId())
					.ifPresent(existing -> refueling.setAccountingTransactionId(existing.getAccountingTransactionId()));
		}
		refueling.setCar(car);

		if (stationId != null) {
			gasStationRepository.findById(stationId).ifPresent(refueling::setStation);
		} else if (quickStationName != null && !quickStationName.trim().isEmpty()) {
			GasStation quickStation = gasStationRepository.findByNameIgnoreCase(quickStationName.trim())
					.orElseGet(() -> {
						GasStation gs = new GasStation();
						gs.setName(quickStationName.trim());
						gs.setBrand(quickStationName.trim());
						if (refueling.getCountry() != null) {
							gs.setCountry(refueling.getCountry());
						}
						return gasStationRepository.save(gs);
					});
			refueling.setStation(quickStation);
		}

		refueling.autoCalculateMetrics();
		Refueling saved = refuelingRepository.save(refueling);

		if (bookInAccounting && saved.getAccountingTransactionId() == null) {
			try {
				refuelingAccountingService.bookRefuelingInAccounting(saved, paymentAccountId, null);
				redirectAttributes.addFlashAttribute("successMessage",
						"Refueling logged and booked in Accounting.");
			} catch (Exception ex) {
				redirectAttributes.addFlashAttribute("errorMessage",
						"Refueling saved, but Accounting booking failed: " + ex.getMessage());
			}
		} else {
			redirectAttributes.addFlashAttribute("successMessage", "Refueling logged successfully.");
		}
		return "redirect:/refuelings?carId=" + carId;
	}

	@PostMapping("/refuelings/{id}/book")
	public String bookRefueling(@PathVariable UUID id,
								@RequestParam(required = false) @Nullable Long carId,
								@RequestParam(required = false) @Nullable UUID paymentAccountId,
								RedirectAttributes redirectAttributes) {
		try {
			refuelingAccountingService.bookRefuelingById(id, paymentAccountId, null);
			redirectAttributes.addFlashAttribute("successMessage", "Refueling booked in Accounting.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Booking failed: " + ex.getMessage());
		}
		return carId != null ? "redirect:/refuelings?carId=" + carId : "redirect:/refuelings";
	}

	@PostMapping("/refuelings/mappings")
	public String saveRefuelingMapping(@RequestParam(defaultValue = "DEFAULT") String mappingKey,
									   @RequestParam(required = false) @Nullable String accountFullName,
									   @RequestParam(required = false) @Nullable String defaultPaymentAccountFullName,
									   @RequestParam(required = false) @Nullable Long carId,
									   RedirectAttributes redirectAttributes) {
		try {
			var saved = refuelingAccountingService.saveMapping(mappingKey, accountFullName, defaultPaymentAccountFullName);
			if (saved == null) {
				redirectAttributes.addFlashAttribute("successMessage", "Removed refueling account mapping for " + mappingKey + ".");
			} else {
				redirectAttributes.addFlashAttribute("successMessage",
						"Mapped refueling (" + saved.getMappingKey() + ") → " + saved.getAccountFullName() + ".");
			}
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to save mapping: " + ex.getMessage());
		}
		return carId != null ? "redirect:/refuelings?carId=" + carId : "redirect:/refuelings";
	}

	@PostMapping("/refuelings/import-from-accounting")
	public String importFromAccounting(@RequestParam UUID splitId,
									   @RequestParam Long carId,
									   @RequestParam BigDecimal liters,
									   @RequestParam(required = false) @Nullable FuelType fuelType,
									   @RequestParam(required = false) @Nullable BigDecimal odometer,
									   RedirectAttributes redirectAttributes) {
		try {
			refuelingAccountingService.importAccountingSplitAsRefueling(splitId, carId, liters, fuelType, odometer);
			redirectAttributes.addFlashAttribute("successMessage", "Imported accounting fuel split as Refueling.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", "Import failed: " + ex.getMessage());
		}
		return "redirect:/refuelings?carId=" + carId;
	}

	@PostMapping("/refuelings/import")
	public String importCsv(@RequestParam("file") MultipartFile file,
							@RequestParam("carId") Long carId,
							@RequestParam(defaultValue = "false") boolean bookInAccounting,
							RedirectAttributes redirectAttributes) {
		Car car = carRepository.findById(carId).orElse(null);
		if (car == null) {
			redirectAttributes.addFlashAttribute("errorMessage", "Please select a valid vehicle for import.");
			return "redirect:/refuelings";
		}

		if (file.isEmpty()) {
			redirectAttributes.addFlashAttribute("errorMessage", "Please choose a valid Spritmonitor CSV file.");
			return "redirect:/refuelings?carId=" + carId;
		}

		try {
			List<Refueling> parsed = spritmonitorCsvService.parseCsv(file.getInputStream(), car);
			if (parsed.isEmpty()) {
				redirectAttributes.addFlashAttribute("errorMessage", "No valid refueling records found in the uploaded CSV file.");
			} else {
				List<Refueling> savedAll = refuelingRepository.saveAll(parsed);
				if (bookInAccounting) {
					int booked = 0;
					int skipped = 0;
					for (Refueling r : savedAll) {
						try {
							refuelingAccountingService.bookRefuelingInAccounting(r, null, null);
							booked++;
						} catch (Exception ex) {
							log.debug("Skipped accounting auto-book for imported refueling {}: {}", Objects.toString(r.getId()), ex.getMessage());
							skipped++;
						}
					}
					redirectAttributes.addFlashAttribute("successMessage",
							"Imported " + savedAll.size() + " refuelings for " + car.getName()
									+ " (" + booked + " booked in Accounting"
									+ (skipped > 0 ? ", " + skipped + " skipped" : "") + ").");
				} else {
					redirectAttributes.addFlashAttribute("successMessage",
							"Successfully imported " + savedAll.size() + " refuelings for " + car.getName() + ".");
				}
			}
		} catch (Exception e) {
			log.error("Failed to parse Spritmonitor CSV: {}", e.getMessage(), e);
			redirectAttributes.addFlashAttribute("errorMessage", "Failed to parse CSV file: " + e.getMessage());
		}

		return "redirect:/refuelings?carId=" + carId;
	}

	@PostMapping("/refuelings/{id}/delete")
	public String deleteRefueling(@PathVariable UUID id,
								  @RequestParam(required = false) @Nullable Long carId,
								  RedirectAttributes redirectAttributes) {
		refuelingRepository.deleteById(id);
		redirectAttributes.addFlashAttribute("successMessage", "Refueling entry deleted successfully.");
		return carId != null ? "redirect:/refuelings?carId=" + carId : "redirect:/refuelings";
	}
}
