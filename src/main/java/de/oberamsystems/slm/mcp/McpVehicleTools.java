package de.oberamsystems.slm.mcp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.converter.StringToOffsetDateTimeConverter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import de.oberamsystems.slm.model.Car;
import de.oberamsystems.slm.model.CarExpense;
import de.oberamsystems.slm.model.CarExpenseAccountMapping;
import de.oberamsystems.slm.model.CarExpenseRepository;
import de.oberamsystems.slm.model.CarExpenseType;
import de.oberamsystems.slm.service.CarExpenseAccountingService;
import de.oberamsystems.slm.model.CarRepository;
import de.oberamsystems.slm.model.CarTrip;
import de.oberamsystems.slm.model.CarTripRepository;
import de.oberamsystems.slm.model.ChargingPoint;
import de.oberamsystems.slm.model.ChargingStation;
import de.oberamsystems.slm.model.ChargingStationRepository;
import de.oberamsystems.slm.model.DrivingStyle;
import de.oberamsystems.slm.model.FuelType;
import de.oberamsystems.slm.model.FuelingType;
import de.oberamsystems.slm.model.GasStation;
import de.oberamsystems.slm.model.GasStationRepository;
import de.oberamsystems.slm.model.PlugType;
import de.oberamsystems.slm.model.Point;
import de.oberamsystems.slm.model.PointRepository;
import de.oberamsystems.slm.model.Refueling;
import de.oberamsystems.slm.model.RefuelingAccountMapping;
import de.oberamsystems.slm.model.RefuelingRepository;
import de.oberamsystems.slm.service.RefuelingAccountingService;
import de.oberamsystems.slm.model.Station;
import de.oberamsystems.slm.model.StationRepository;
import de.oberamsystems.slm.model.StationType;
import de.oberamsystems.slm.model.TireType;

@Service
public class McpVehicleTools {

	private static final Logger log = LoggerFactory.getLogger(McpVehicleTools.class);

	@Autowired
	private RefuelingRepository refuelingRepository;

	@Autowired
	private CarRepository carRepository;

	@Autowired
	private CarExpenseRepository carExpenseRepository;

	@Autowired
	private CarExpenseAccountingService carExpenseAccountingService;

	@Autowired
	private RefuelingAccountingService refuelingAccountingService;

	@Autowired
	private StationRepository stationRepository;

	@Autowired
	private GasStationRepository gasStationRepository;

	@Autowired
	private ChargingStationRepository chargingStationRepository;

	@Autowired
	private CarTripRepository carTripRepository;

	@Autowired
	private PointRepository pointRepository;

	@Tool(description = "Retrieve vehicle refuelings history with fuel volume, costs, consumption, and gas stations")
	public List<Map<String, Object>> getRefuelings(
			@ToolParam(description = "Optional car ID to filter by. If omitted, returns refuelings for all vehicles") Long carId,
			@ToolParam(description = "Maximum number of records to return (defaults to 20)") Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 20;
		List<Refueling> list = (carId != null)
				? refuelingRepository.findByCarIdOrderByFuelingDateDesc(carId)
				: refuelingRepository.findAllByOrderByFuelingDateDesc();

		List<Map<String, Object>> result = new ArrayList<>();
		for (int i = 0; i < list.size() && i < max; i++) {
			Refueling r = list.get(i);
			Map<String, Object> m = new HashMap<>();
			m.put("id", r.getId() != null ? r.getId().toString() : null);
			m.put("carId", r.getCar() != null ? r.getCar().getId() : null);
			m.put("carName", r.getCar() != null ? r.getCar().getName() : null);
			m.put("fuelingDate", r.getFuelingDate() != null ? r.getFuelingDate().toString() : null);
			m.put("liters", r.getLiters());
			m.put("costPerLiter", r.getCostPerLiter());
			m.put("totalCost", r.getTotalCost());
			m.put("odometer", r.getOdometer());
			m.put("tripDistance", r.getTripDistance());
			m.put("calculatedConsumption", r.getCalculatedConsumption());
			m.put("stationName", r.getStation() != null ? r.getStation().getName() : (r.getLocation() != null ? r.getLocation() : null));
			m.put("country", r.getCountry());
			m.put("fuelType", r.getFuelType() != null ? r.getFuelType().name() : null);
			m.put("fuelingType", r.getFuelingType() != null ? r.getFuelingType().name() : null);
			result.add(m);
		}
		return result;
	}

	@Tool(description = "Record a new vehicle refueling entry")
	public Map<String, Object> logRefueling(
			@ToolParam(description = "ID of the vehicle refueled") Long carId,
			@ToolParam(description = "Date and time of refueling in ISO-8601 format (e.g. 2026-10-19T14:30:00)") String dateTime,
			@ToolParam(description = "Amount of fuel in liters") Double liters,
			@ToolParam(description = "Optional total cost in currency (e.g. 75.50)") Double totalCost,
			@ToolParam(description = "Optional cost per liter in currency (e.g. 1.689)") Double costPerLiter,
			@ToolParam(description = "Optional odometer reading in kilometers") Double odometer,
			@ToolParam(description = "Optional trip distance in kilometers since last fueling") Double tripDistance,
			@ToolParam(description = "Optional fuel type (DIESEL, PREMIUM_DIESEL, SUPER_E10, SUPER_E5, SUPER_PLUS, LPG, CNG, ELECTRICITY, HYDROGEN, OTHER)") String fuelType,
			@ToolParam(description = "Optional fueling type (FULL, PARTIAL, FIRST)") String fuelingType,
			@ToolParam(description = "Optional gas station name or brand") String stationName,
			@ToolParam(description = "Optional ISO 3166-1 alpha-2 country code (e.g. DE, AT, IT)") String country) {

		Map<String, Object> resp = new HashMap<>();
		Car car = carRepository.findById(carId).orElse(null);
		if (car == null) {
			resp.put("error", "Vehicle with ID " + carId + " not found");
			return resp;
		}

		Refueling r = new Refueling();
		r.setCar(car);
		if (dateTime != null) {
			OffsetDateTime parsed = StringToOffsetDateTimeConverter.parse(dateTime);
			r.setFuelingDate(parsed != null ? parsed : OffsetDateTime.now(TimeZoneConfig.getZoneId()));
		} else {
			r.setFuelingDate(OffsetDateTime.now(TimeZoneConfig.getZoneId()));
		}
		if (liters != null) {
			r.setLiters(BigDecimal.valueOf(liters));
		}
		if (totalCost != null) {
			r.setTotalCost(BigDecimal.valueOf(totalCost));
		}
		if (costPerLiter != null) {
			r.setCostPerLiter(BigDecimal.valueOf(costPerLiter));
		}
		if (odometer != null) {
			r.setOdometer(BigDecimal.valueOf(odometer));
		}
		if (tripDistance != null) {
			r.setTripDistance(BigDecimal.valueOf(tripDistance));
		}
		if (fuelType != null) {
			try {
				r.setFuelType(FuelType.valueOf(fuelType.toUpperCase(Locale.ROOT)));
			} catch (IllegalArgumentException ex) {
				log.warn("Ignoring unrecognized fuelType '{}': {}", fuelType, ex.getMessage());
			}
		}
		if (fuelingType != null) {
			try {
				r.setFuelingType(FuelingType.valueOf(fuelingType.toUpperCase(Locale.ROOT)));
			} catch (IllegalArgumentException ex) {
				log.warn("Ignoring unrecognized fuelingType '{}': {}", fuelingType, ex.getMessage());
			}
		}
		if (country != null && !country.isBlank()) {
			r.setCountry(country.trim().toUpperCase(Locale.ROOT));
		}

		if (stationName != null && !stationName.isBlank()) {
			GasStation gs = gasStationRepository.findByNameIgnoreCase(stationName.trim())
					.orElseGet(() -> {
						GasStation newGs = new GasStation();
						newGs.setName(stationName.trim());
						newGs.setBrand(stationName.trim());
						if (r.getCountry() != null) {
							newGs.setCountry(r.getCountry());
						}
						return gasStationRepository.save(newGs);
					});
			r.setStation(gs);
		}

		r.autoCalculateMetrics();
		Refueling saved = refuelingRepository.save(r);

		resp.put("id", String.valueOf(saved.getId()));
		resp.put("carName", car.getName());
		resp.put("fuelingDate", saved.getFuelingDate().toString());
		resp.put("liters", saved.getLiters());
		resp.put("totalCost", saved.getTotalCost());
		resp.put("calculatedConsumption", saved.getCalculatedConsumption());
		resp.put("status", "SUCCESS");
		return resp;
	}

	@Tool(description = "List fuel and EV charging stations")
	public List<Map<String, Object>> getStations(
			@ToolParam(description = "Optional filter by station type: GAS_STATION, CHARGING_STATION, H2_STATION, OTHER") String stationType,
			@ToolParam(description = "Optional ISO 3166-1 alpha-2 country code (e.g. DE, AT)") String country) {

		List<Station> stations;
		if (stationType != null && !stationType.isBlank()) {
			try {
				StationType st = StationType.valueOf(stationType.toUpperCase(Locale.ROOT));
				stations = stationRepository.findByStationTypeOrderByNameAsc(st);
			} catch (IllegalArgumentException e) {
				stations = stationRepository.findAllByOrderByNameAsc();
			}
		} else if (country != null && !country.isBlank()) {
			stations = stationRepository.findByCountryOrderByNameAsc(country.trim().toUpperCase(Locale.ROOT));
		} else {
			stations = stationRepository.findAllByOrderByNameAsc();
		}

		List<Map<String, Object>> result = new ArrayList<>();
		for (Station s : stations) {
			Map<String, Object> m = new HashMap<>();
			m.put("id", String.valueOf(s.getId()));
			m.put("name", s.getName());
			m.put("brand", s.getBrand());
			m.put("stationType", s.getStationType() != null ? s.getStationType().name() : null);
			m.put("city", s.getCity());
			m.put("country", s.getCountry());
			if (s instanceof GasStation gs) {
				m.put("tankentankenId", gs.getTankentankenId() != null ? gs.getTankentankenId().toString() : null);
			} else if (s instanceof ChargingStation cs) {
				m.put("operator", cs.getOperator());
				m.put("maxPowerKw", cs.getMaxPowerKw());
				m.put("pointsCount", cs.getChargingPoints() != null ? cs.getChargingPoints().size() : 0);
			}
			result.add(m);
		}
		return result;
	}

	@Tool(description = "Provision a new gas or EV charging station")
	public Map<String, Object> createStation(
			@ToolParam(description = "Station name (e.g. Shell Tankstelle or Ionity Charging Hub)") String name,
			@ToolParam(description = "Station type: GAS_STATION or CHARGING_STATION") String stationType,
			@ToolParam(description = "Optional brand (e.g. Shell, Aral, Ionity)") String brand,
			@ToolParam(description = "Optional operator for EV charging stations (e.g. EnBW, Tesla)") String operator,
			@ToolParam(description = "Optional city") String city,
			@ToolParam(description = "Optional ISO 3166-1 alpha-2 country code (e.g. DE)") String country,
			@ToolParam(description = "Optional TankenTanken UUID for gas stations") String tankentankenId) {

		Map<String, Object> resp = new HashMap<>();
		Station saved;
		if ("CHARGING_STATION".equalsIgnoreCase(stationType)) {
			ChargingStation cs = new ChargingStation();
			cs.setName(name);
			cs.setBrand(brand);
			cs.setOperator(operator);
			cs.setCity(city);
			if (country != null) cs.setCountry(country.trim().toUpperCase(Locale.ROOT));
			saved = chargingStationRepository.save(cs);
		} else {
			GasStation gs = new GasStation();
			gs.setName(name);
			gs.setBrand(brand);
			gs.setCity(city);
			if (country != null) gs.setCountry(country.trim().toUpperCase(Locale.ROOT));
			if (tankentankenId != null && !tankentankenId.isBlank()) {
				try {
					gs.setTankentankenId(UUID.fromString(tankentankenId.trim()));
				} catch (IllegalArgumentException ex) {
					log.warn("Ignoring invalid tankentankenId UUID '{}': {}", tankentankenId, ex.getMessage());
				}
			}
			saved = gasStationRepository.save(gs);
		}

		resp.put("id", String.valueOf(saved.getId()));
		resp.put("name", saved.getName());
		resp.put("stationType", saved.getStationType().name());
		resp.put("status", "SUCCESS");
		return resp;
	}

	@Tool(description = "Retrieve vehicle expense history across the 23 Spritmonitor categories (maintenance, repairs, tax, insurance, etc.)")
	public List<Map<String, Object>> getCarExpenses(
			@ToolParam(description = "Optional car ID to filter by. If omitted, returns expenses for all vehicles") Long carId,
			@ToolParam(description = "Optional category filter (e.g. MAINTENANCE, REPAIR, INSURANCE, TAX, etc.)") String expenseType,
			@ToolParam(description = "Maximum number of records to return (defaults to 25)") Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 25;
		List<CarExpense> list = (carId != null)
				? carExpenseRepository.findByCarIdOrderByExpenseDateDesc(carId)
				: carExpenseRepository.findAllByOrderByExpenseDateDesc();

		List<Map<String, Object>> result = new ArrayList<>();
		for (CarExpense exp : list) {
			if (expenseType != null && !expenseType.isBlank()
					&& !exp.getExpenseType().name().equalsIgnoreCase(expenseType.trim())) {
				continue;
			}
			Map<String, Object> m = new HashMap<>();
			m.put("id", exp.getId() != null ? exp.getId().toString() : null);
			m.put("carId", exp.getCar() != null ? exp.getCar().getId() : null);
			m.put("carName", exp.getCar() != null ? exp.getCar().getName() : null);
			m.put("expenseDate", exp.getExpenseDate() != null ? exp.getExpenseDate().toString() : null);
			m.put("expenseType", exp.getExpenseType().name());
			m.put("categoryLabel", exp.getExpenseType().getDisplayName());
			m.put("amount", exp.getAmount());
			m.put("isCredit", exp.isCredit());
			m.put("odometer", exp.getOdometer());
			m.put("title", exp.getTitle());
			m.put("note", exp.getNote());
			m.put("accountingTransactionId", exp.getAccountingTransaction() != null ? String.valueOf(exp.getAccountingTransaction().getId()) : null);
			result.add(m);
			if (result.size() >= max) {
				break;
			}
		}
		return result;
	}

	@Tool(description = "Log a car-related expense using the 23 Spritmonitor categories (e.g. MAINTENANCE, REPAIR, INSURANCE, TAX, INSPECTION, REFUND, GHG_QUOTA), optionally booking it directly into /accounting")
	public Map<String, Object> logCarExpense(
			@ToolParam(description = "ID of the vehicle") Long carId,
			@ToolParam(description = "Expense type from Spritmonitor taxonomy (e.g. MAINTENANCE, REPAIR, TIRE_CHANGE, OIL_CHANGE, INSURANCE, TAX, INSPECTION, CARE, REFUND, FINE, PARKING_FEE, TOLL, SPARE_PARTS, CHARGING_BASE_FEE, DIGITAL_SERVICES, GHG_QUOTA)") String expenseType,
			@ToolParam(description = "Expense amount in EUR (positive number)") Double amount,
			@ToolParam(description = "Expense date in YYYY-MM-DD format (defaults to today if omitted)", required = false) @Nullable String expenseDate,
			@ToolParam(description = "Optional vehicle mileage (odometer in km)", required = false) @Nullable Double odometer,
			@ToolParam(description = "Optional title / short description", required = false) @Nullable String title,
			@ToolParam(description = "Optional detailed note or invoice reference", required = false) @Nullable String note,
			@ToolParam(description = "If true, also book this expense in /accounting using the category's mapped account (default false)", required = false) @Nullable Boolean bookInAccounting,
			@ToolParam(description = "Optional counter/payment account full name in /accounting (e.g. 'Aktiva:Barvermögen:Girokonto')", required = false) @Nullable String paymentAccountFullName) {

		Map<String, Object> resp = new HashMap<>();
		Optional<Car> carOpt = carRepository.findById(carId);
		if (carOpt.isEmpty()) {
			resp.put("status", "ERROR");
			resp.put("message", "Vehicle not found with ID: " + carId);
			return resp;
		}

		CarExpenseType type;
		try {
			type = CarExpenseType.valueOf(expenseType.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			resp.put("status", "ERROR");
			resp.put("message", "Unknown expenseType: " + expenseType + ". Valid types: " + java.util.Arrays.toString(CarExpenseType.values()));
			return resp;
		}

		LocalDate date = (expenseDate != null && !expenseDate.isBlank())
				? LocalDate.parse(expenseDate.trim())
				: LocalDate.now(TimeZoneConfig.getZoneId());

		BigDecimal amountBd = BigDecimal.valueOf(amount != null ? amount : 0.0);
		BigDecimal odoBd = odometer != null ? BigDecimal.valueOf(odometer) : null;
		String t = (title != null && !title.isBlank()) ? title.trim() : type.getDisplayName();

		CarExpense exp = new CarExpense(carOpt.get(), type, date, odoBd, amountBd, t, note);
		CarExpense saved = carExpenseRepository.save(exp);

		if (Boolean.TRUE.equals(bookInAccounting)) {
			var tx = carExpenseAccountingService.bookExpenseInAccounting(saved, null, paymentAccountFullName);
			resp.put("accountingTransactionId", String.valueOf(tx.getId()));
		}

		resp.put("id", String.valueOf(saved.getId()));
		resp.put("carId", carId);
		resp.put("expenseType", saved.getExpenseType().name());
		resp.put("amount", saved.getAmount());
		resp.put("isCredit", saved.isCredit());
		resp.put("status", "SUCCESS");
		return resp;
	}

	@Tool(description = "List all configured mappings from CarExpenseType categories to Accounting account full names")
	public List<Map<String, Object>> listCarExpenseAccountMappings() {
		Map<CarExpenseType, CarExpenseAccountMapping> mappings = carExpenseAccountingService.getMappingsMap();
		List<Map<String, Object>> list = new ArrayList<>();
		for (CarExpenseType type : CarExpenseType.values()) {
			CarExpenseAccountMapping m = mappings.get(type);
			if (m != null) {
				Map<String, Object> entry = new LinkedHashMap<>();
				entry.put("expenseType", type.name());
				entry.put("displayName", type.getDisplayName());
				entry.put("accountFullName", m.getAccountFullName());
				entry.put("defaultPaymentAccountFullName", m.getDefaultPaymentAccountFullName());
				list.add(entry);
			}
		}
		return list;
	}

	@Tool(description = "Configure or clear the Accounting account mapping for a CarExpenseType (e.g. INSPECTION -> Aufwendungen:Fahrtkosten:Auto:TÜV)")
	public Map<String, Object> setCarExpenseAccountMapping(
			@ToolParam(description = "CarExpenseType enum name (e.g. INSURANCE, MAINTENANCE, REPAIR, INSPECTION, TAX)") String expenseType,
			@ToolParam(description = "Target Accounting account fullName (blank to remove mapping)", required = false) @Nullable String accountFullName,
			@ToolParam(description = "Optional default payment account fullName (e.g. 'Aktiva:Barvermögen:Girokonto')", required = false) @Nullable String defaultPaymentAccountFullName) {

		CarExpenseType type = CarExpenseType.valueOf(expenseType.trim().toUpperCase(Locale.ROOT));
		CarExpenseAccountMapping saved = carExpenseAccountingService.saveMapping(type, accountFullName, defaultPaymentAccountFullName);
		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("expenseType", type.name());
		resp.put("accountFullName", saved != null ? saved.getAccountFullName() : null);
		resp.put("defaultPaymentAccountFullName", saved != null ? saved.getDefaultPaymentAccountFullName() : null);
		resp.put("status", "SUCCESS");
		return resp;
	}

	@Tool(description = "List all configured Accounting account mappings for vehicle refuelings (DEFAULT and optional FuelType overrides)")
	public List<Map<String, Object>> listRefuelingAccountMappings() {
		List<Map<String, Object>> list = new ArrayList<>();
		for (RefuelingAccountMapping m : refuelingAccountingService.getMappingsMap().values()) {
			Map<String, Object> entry = new LinkedHashMap<>();
			entry.put("mappingKey", m.getMappingKey());
			entry.put("accountFullName", m.getAccountFullName());
			entry.put("defaultPaymentAccountFullName", m.getDefaultPaymentAccountFullName());
			list.add(entry);
		}
		return list;
	}

	@Tool(description = "Configure or clear the Accounting account mapping for refuelings (use mappingKey='DEFAULT' or a FuelType like DIESEL, SUPER_E10, ELECTRIC)")
	public Map<String, Object> setRefuelingAccountMapping(
			@ToolParam(description = "Mapping key: 'DEFAULT' or a FuelType enum name (e.g. DIESEL, SUPER_E10, SUPER_E5, ELECTRIC)") String mappingKey,
			@ToolParam(description = "Target Accounting expense account fullName (blank to clear mapping)", required = false) @Nullable String accountFullName,
			@ToolParam(description = "Optional default payment account fullName (e.g. 'Aktiva:Barvermögen:Girokonto')", required = false) @Nullable String defaultPaymentAccountFullName) {
		RefuelingAccountMapping saved = refuelingAccountingService.saveMapping(
				mappingKey, accountFullName, defaultPaymentAccountFullName);
		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("mappingKey", saved != null ? saved.getMappingKey() : mappingKey.trim().toUpperCase(Locale.ROOT));
		resp.put("accountFullName", saved != null ? saved.getAccountFullName() : null);
		resp.put("defaultPaymentAccountFullName", saved != null ? saved.getDefaultPaymentAccountFullName() : null);
		resp.put("status", "SUCCESS");
		return resp;
	}

	@Tool(description = "Book an existing unlinked vehicle refueling in /accounting using its configured fuel account mapping")
	public Map<String, Object> bookRefuelingInAccounting(
			@ToolParam(description = "UUID of the Refueling to book") String refuelingId,
			@ToolParam(description = "Optional payment account fullName override (e.g. 'Aktiva:Barvermögen:Girokonto')", required = false) @Nullable String paymentAccountFullName) {
		UUID id = UUID.fromString(refuelingId.trim());
		var tx = refuelingAccountingService.bookRefuelingById(id, null, paymentAccountFullName);
		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("refuelingId", id.toString());
		resp.put("accountingTransactionId", String.valueOf(tx.getId()));
		resp.put("entryDate", tx.getEntryDate().toString());
		resp.put("description", tx.getDescription());
		resp.put("status", "SUCCESS");
		return resp;
	}

	@Tool(description = "Update vehicle lifecycle parameters: target sell date and estimated residual value for TCO calculations")
	public Map<String, Object> updateVehicleLifecycleParameters(
			@ToolParam(description = "ID of the vehicle") Long carId,
			@ToolParam(description = "Expected future sell date in YYYY-MM-DD format") String targetSellDate,
			@ToolParam(description = "Expected residual value in EUR at target sell date") Double residualValue) {

		Map<String, Object> resp = new HashMap<>();
		Optional<Car> carOpt = carRepository.findById(carId);
		if (carOpt.isEmpty()) {
			resp.put("status", "ERROR");
			resp.put("message", "Vehicle not found with ID: " + carId);
			return resp;
		}

		Car car = carOpt.get();
		if (targetSellDate != null && !targetSellDate.isBlank()) {
			car.setTargetSellDate(LocalDate.parse(targetSellDate.trim()));
		}
		if (residualValue != null) {
			car.setResidualValue(residualValue);
		}
		carRepository.save(car);

		resp.put("carId", car.getId());
		resp.put("targetSellDate", car.getTargetSellDate() != null ? car.getTargetSellDate().toString() : null);
		resp.put("residualValue", car.getResidualValue());
		resp.put("status", "SUCCESS");
		return resp;
	}

	@Tool(description = "List all registered vehicles (cars) sorted alphabetically by name. Use this to resolve carId before logging or querying refuelings, car expenses, or car trips.")
	public List<Map<String, Object>> listCars() {
		return carRepository.findAll().stream()
				.sorted(Comparator.comparing(c -> c.getName() != null ? c.getName() : "", String.CASE_INSENSITIVE_ORDER))
				.map(c -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", c.getId());
					m.put("name", c.getName());
					m.put("modelName", c.getModelName());
					m.put("vin", c.getVin());
					m.put("manufacturer", c.getManufacturer() != null ? c.getManufacturer().getName() : null);
					m.put("purchaseDate", c.getPurchaseDate() != null ? c.getPurchaseDate().toString() : null);
					m.put("targetSellDate", c.getTargetSellDate() != null ? c.getTargetSellDate().toString() : null);
					m.put("residualValue", c.getResidualValue());
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Retrieve recent car trips ordered by most recent first, optionally filtered by carId")
	public List<Map<String, Object>> getCarTrips(
			@ToolParam(description = "Optional car ID to filter by", required = false) @Nullable Long carId,
			@ToolParam(description = "Maximum number of trips to return (default 20)", required = false) @Nullable Integer limit) {

		int max = (limit != null && limit > 0) ? limit : 20;
		return carTripRepository.findAllByOrderByStartDesc().stream()
				.filter(t -> carId == null || (t.getCar() != null && carId.equals(t.getCar().getId())))
				.limit(max)
				.map(t -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", t.getId());
					m.put("carId", t.getCar() != null ? t.getCar().getId() : null);
					m.put("carName", t.getCar() != null ? t.getCar().getName() : null);
					m.put("startPointId", t.getStartPoint() != null ? t.getStartPoint().getId() : null);
					m.put("startPointName", t.getStartPoint() != null ? t.getStartPoint().getName() : null);
					m.put("endPointId", t.getEndPoint() != null ? t.getEndPoint().getId() : null);
					m.put("endPointName", t.getEndPoint() != null ? t.getEndPoint().getName() : null);
					m.put("distanceKm", t.getDistance());
					m.put("start", t.getStart() != null ? t.getStart().toString() : null);
					m.put("end", t.getEnd() != null ? t.getEnd().toString() : null);
					m.put("durationMinutes", t.getDuration() != null ? t.getDuration().toMinutes() : null);
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Log a completed car trip between two saved spatial map points; PostGIS automatically calculates the geodesic distance in km")
	public Map<String, Object> logCarTrip(
			@ToolParam(description = "ID of the vehicle (use listCars to look up)") Long carId,
			@ToolParam(description = "ID of the start Point (use listPoints to look up)") Long startPointId,
			@ToolParam(description = "ID of the end Point (use listPoints to look up)") Long endPointId,
			@ToolParam(description = "Trip start time in format YYYY-MM-DDTHH:mm") String startStr,
			@ToolParam(description = "Trip end time in format YYYY-MM-DDTHH:mm") String endStr) {

		Car car = carRepository.findById(carId)
				.orElseThrow(() -> new IllegalArgumentException("Vehicle not found with ID: " + carId));
		Point startPoint = pointRepository.findById(startPointId)
				.orElseThrow(() -> new IllegalArgumentException("Start point not found with ID: " + startPointId));
		Point endPoint = pointRepository.findById(endPointId)
				.orElseThrow(() -> new IllegalArgumentException("End point not found with ID: " + endPointId));
		OffsetDateTime start = StringToOffsetDateTimeConverter.parse(startStr);
		OffsetDateTime end = StringToOffsetDateTimeConverter.parse(endStr);
		if (start == null || end == null) {
			throw new IllegalArgumentException("Invalid start or end datetime: " + startStr + ", " + endStr);
		}

		CarTrip trip = new CarTrip();
		trip.setCar(car);
		trip.setStartPoint(startPoint);
		trip.setEndPoint(endPoint);
		trip.setStart(start);
		trip.setEnd(end);
		trip = carTripRepository.saveAndFlush(trip);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", trip.getId());
		res.put("carName", car.getName());
		res.put("startPoint", startPoint.getName());
		res.put("endPoint", endPoint.getName());
		res.put("distanceKm", trip.getDistance());
		res.put("start", trip.getStart().toString());
		res.put("end", trip.getEnd().toString());
		res.put("status", "SUCCESS");
		return res;
	}

	@Tool(description = "List all saved spatial map points sorted alphabetically by name. Use this to resolve pointId for car trips, romantic dates, or doctors.")
	public List<Map<String, Object>> listPoints(
			@ToolParam(description = "Optional keyword to match point name or description", required = false) @Nullable String search) {

		String needle = (search != null && !search.isBlank()) ? search.trim().toLowerCase(Locale.ROOT) : null;
		return pointRepository.findAll().stream()
				.sorted(Comparator.comparing(Point::getName, String.CASE_INSENSITIVE_ORDER))
				.filter(p -> needle == null
						|| p.getName().toLowerCase(Locale.ROOT).contains(needle)
						|| (p.getDescription() != null && p.getDescription().toLowerCase(Locale.ROOT).contains(needle)))
				.map(p -> {
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("id", p.getId());
					m.put("name", p.getName());
					m.put("description", p.getDescription());
					m.put("latitude", p.getLatitude());
					m.put("longitude", p.getLongitude());
					m.put("isHome", p.getIsHome());
					return m;
				})
				.collect(Collectors.toList());
	}

	@Tool(description = "Create a new spatial map point with name, optional description, and WGS84 latitude/longitude coordinates")
	public Map<String, Object> createPoint(
			@ToolParam(description = "Name of the location/point") String name,
			@ToolParam(description = "Optional description or address", required = false) @Nullable String description,
			@ToolParam(description = "Optional WGS84 latitude (e.g. 48.137154)", required = false) @Nullable Double latitude,
			@ToolParam(description = "Optional WGS84 longitude (e.g. 11.576124)", required = false) @Nullable Double longitude,
			@ToolParam(description = "True if this point is the user's home location (default false)", required = false) @Nullable Boolean isHome) {

		Point point = new Point(null, name.trim(), description, latitude, longitude, Boolean.TRUE.equals(isHome));
		point = pointRepository.save(point);

		Map<String, Object> res = new LinkedHashMap<>();
		res.put("id", point.getId());
		res.put("name", point.getName());
		res.put("latitude", point.getLatitude());
		res.put("longitude", point.getLongitude());
		res.put("status", "SUCCESS");
		return res;
	}
}
