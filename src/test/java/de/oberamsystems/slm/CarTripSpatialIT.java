package de.oberamsystems.slm;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import de.oberamsystems.slm.config.TimeZoneConfig;
import de.oberamsystems.slm.model.Car;
import de.oberamsystems.slm.model.CarRepository;
import de.oberamsystems.slm.model.CarTrip;
import de.oberamsystems.slm.model.CarTripRepository;
import de.oberamsystems.slm.model.Manufacturer;
import de.oberamsystems.slm.model.ManufacturerRepository;
import de.oberamsystems.slm.model.Point;
import de.oberamsystems.slm.model.PointRepository;
import de.oberamsystems.slm.model.Vendor;
import de.oberamsystems.slm.model.VendorRepository;

@Transactional
public class CarTripSpatialIT extends AbstractIntegrationTest {

    @Autowired
    private PointRepository pointRepository;

    @Autowired
    private CarTripRepository carTripRepository;

    @Autowired
    private CarRepository carRepository;

    @Autowired
    private ManufacturerRepository manufacturerRepository;

    @Autowired
    private VendorRepository vendorRepository;

    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    @Test
    public void testPostgisCarTripDistanceTriggers() {
        Manufacturer m = manufacturerRepository.saveAndFlush(new Manufacturer(null, "BMW AG", "Munich", null));
        Vendor v = vendorRepository.saveAndFlush(new Vendor(null, "BMW Munich"));
        Car car = new Car();
        car.setName("BMW i4");
        car.setModelName("i4 eDrive40");
        car.setManufacturer(m);
        car.setVendor(v);
        car = carRepository.saveAndFlush(car);

        // Frankfurt am Main coordinates
        Point p1 = new Point(null, "Frankfurt Central", "Frankfurt Hbf", 50.1071, 8.6638, false);
        p1 = pointRepository.saveAndFlush(p1);

        // Munich Central coordinates (~304 km from Frankfurt)
        Point p2 = new Point(null, "Munich Central", "München Hbf", 48.1402, 11.5583, false);
        p2 = pointRepository.saveAndFlush(p2);

        OffsetDateTime start = OffsetDateTime.now(TimeZoneConfig.getZoneId()).minusHours(4);
        OffsetDateTime end = start.plusHours(3);

        CarTrip trip = new CarTrip(null, car, p1, p2, start, end, null);
        trip = carTripRepository.saveAndFlush(trip);
        entityManager.refresh(trip);

        assertNotNull(trip.getDistance(), "CarTrip trigger must calculate distance on insert");
        assertTrue(trip.getDistance() >= 300.0 && trip.getDistance() <= 315.0,
                "Distance between Frankfurt and Munich should be ~304 km, got: " + trip.getDistance());

        // Move p2 to Berlin (~424 km from Frankfurt) and verify point-change trigger updates car_trip.distance
        p2.setLatitude(52.5200);
        p2.setLongitude(13.4050);
        pointRepository.saveAndFlush(p2);
        entityManager.clear();

        CarTrip updatedTrip = carTripRepository.findById(trip.getId()).orElseThrow();
        assertNotNull(updatedTrip.getDistance());
        assertTrue(updatedTrip.getDistance() >= 415.0 && updatedTrip.getDistance() <= 435.0,
                "Updated distance between Frankfurt and Berlin should be ~424 km, got: " + updatedTrip.getDistance());
    }
}
