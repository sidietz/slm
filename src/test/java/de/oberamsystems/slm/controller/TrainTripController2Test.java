package de.oberamsystems.slm.controller;

import de.oberamsystems.slm.model.*;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ConcurrentModel;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyLong;

public class TrainTripController2Test {

    @Test
    public void testTrainTrips() throws Exception {
        TrainTripController2 controller = new TrainTripController2();
        
        TrainTrip2Repository repo = mock(TrainTrip2Repository.class);
        TrainStation2Repository stationRepo = mock(TrainStation2Repository.class);
        TrainLineRepository lineRepo = mock(TrainLineRepository.class);
        
        java.lang.reflect.Field f1 = TrainTripController2.class.getDeclaredField("repo");
        f1.setAccessible(true);
        f1.set(controller, repo);
        
        java.lang.reflect.Field f2 = TrainTripController2.class.getDeclaredField("stationRepo");
        f2.setAccessible(true);
        f2.set(controller, stationRepo);
        
        java.lang.reflect.Field f3 = TrainTripController2.class.getDeclaredField("lineRepo");
        f3.setAccessible(true);
        f3.set(controller, lineRepo);
        
        ConcurrentModel model = new ConcurrentModel();
        
        TrainLine line = new TrainLine(1L, "Line", "Desc", new java.util.HashSet<>());
        TrainStation2 station1 = new TrainStation2(10L, "MH", "München Hbf");
        TrainStation2 station2 = new TrainStation2(20L, "NN", "Nürnberg Hbf");
        
        when(lineRepo.findAll()).thenReturn(List.of(line));
        when(lineRepo.findById(anyLong())).thenReturn(Optional.of(line));
        when(lineRepo.getReferenceById(anyLong())).thenReturn(line);
        when(lineRepo.existsById(anyLong())).thenReturn(true);
        
        when(stationRepo.findAll()).thenReturn(List.of(station1, station2));
        when(stationRepo.findById(10L)).thenReturn(Optional.of(station1));
        when(stationRepo.findById(20L)).thenReturn(Optional.of(station2));
        when(stationRepo.existsById(anyLong())).thenReturn(true);
        when(stationRepo.findByLines_Id(anyLong())).thenReturn(List.of(station1, station2));
        
        // GET /train-trips
        String view = controller.addTrainTrips(1L, model);
        assertEquals("train-trips", view);
        assertTrue(model.containsAttribute("lineStationsMap"));
        
        // POST /train-trips validation failure (missing stations)
        TrainTrip2 ttEmpty = new TrainTrip2();
        String viewFail = controller.submitTrainTrips(1L, ttEmpty, model);
        assertEquals("train-trips", viewFail);
        assertEquals("Origin and destination stations are required.", model.getAttribute("errorMessage"));
        
        // POST /train-trips validation failure (missing line)
        ConcurrentModel modelNoLine = new ConcurrentModel();
        when(lineRepo.existsById(999L)).thenReturn(false);
        when(lineRepo.findById(999L)).thenReturn(Optional.empty());
        TrainTrip2 ttNoLine = new TrainTrip2();
        ttNoLine.setOrigin(station1);
        ttNoLine.setDestination(station2);
        String viewNoLine = controller.submitTrainTrips(null, null, null, 10L, 20L, null, null, ttNoLine, modelNoLine, null);
        assertEquals("train-trips", viewNoLine);
        assertEquals("Train line is required.", modelNoLine.getAttribute("errorMessage"));
        
        // POST /train-trips successful creation
        ConcurrentModel modelSuccess = new ConcurrentModel();
        TrainTrip2 ttSuccess = new TrainTrip2();
        ttSuccess.setLine(line);
        ttSuccess.setOrigin(station1);
        ttSuccess.setDestination(station2);
        String viewSuccess = controller.submitTrainTrips(null, 1L, null, 10L, 20L, null, null, ttSuccess, modelSuccess, null);
        assertEquals("redirect:/train-trips", viewSuccess);
        
        // GET /train-trips with null
        String view2b = controller.addTrainTrips(null, model);
        assertEquals("train-trips", view2b);
        
        // GET /train-stations
        String view3 = controller.addTrainStations(1L, model);
        assertEquals("train-stations", view3);
        
        // POST /train-stations
        TrainStation2Dto tsdto = new TrainStation2Dto();
        tsdto.setLineId(1L);
        tsdto.setDs100("TEST");
        tsdto.setName("Test Station");
        String view4 = controller.submitTrainStations(tsdto, model);
        assertEquals("redirect:/train-stations", view4);
        
        // GET /train-lines
        String view5 = controller.addTrainLines(1L, model);
        assertEquals("train-lines", view5);
        
        // POST /train-lines
        TrainLine tl = new TrainLine();
        String view6 = controller.submitTrainLines(tl, model);
        assertEquals("redirect:/train-lines", view6);
    }
}
