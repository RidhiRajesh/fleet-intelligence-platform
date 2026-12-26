package com.fleetintelligence.tracking;

import com.fleetintelligence.vehicle.Vehicle;
import com.fleetintelligence.vehicle.VehicleNotFoundException;
import com.fleetintelligence.vehicle.VehicleRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class TrackingDeviceService {

    private final TrackingDeviceRepository trackingDeviceRepository;
    private final VehicleRepository vehicleRepository;

    public TrackingDeviceService(
            TrackingDeviceRepository trackingDeviceRepository,
            VehicleRepository vehicleRepository
    ) {
        this.trackingDeviceRepository = trackingDeviceRepository;
        this.vehicleRepository = vehicleRepository;
    }

    @Transactional(readOnly = true)
    public List<TrackingDeviceResponse> listDevices() {
        return trackingDeviceRepository.findAllWithVehicle()
                .stream()
                .map(TrackingDeviceResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public TrackingDeviceResponse getDevice(Long id) {
        TrackingDevice device = trackingDeviceRepository.findByIdWithVehicle(id)
                .orElseThrow(() -> new TrackingDeviceNotFoundException("Tracking device not found with id: " + id));
        return TrackingDeviceResponse.from(device);
    }

    @Transactional
    public TrackingDeviceResponse createDevice(CreateTrackingDeviceRequest request) {
        String normalizedIdentifier = TrackingDevice.normalizeIdentifier(request.deviceIdentifier());
        if (trackingDeviceRepository.existsByDeviceIdentifierIgnoreCase(normalizedIdentifier)) {
            throw new TrackingDeviceConflictException(
                    "A tracking device with identifier '" + normalizedIdentifier + "' already exists"
            );
        }

        Vehicle vehicle = null;
        if (request.vehicleId() != null) {
            vehicle = vehicleRepository.findById(request.vehicleId())
                    .orElseThrow(() -> new VehicleNotFoundException(request.vehicleId()));
            if (trackingDeviceRepository.existsByVehicleId(vehicle.getId())) {
                throw new TrackingDeviceConflictException(
                        "Vehicle '" + vehicle.getRegistrationNumber() + "' already has a tracking device attached"
                );
            }
        }

        TrackingDevice device = new TrackingDevice(normalizedIdentifier, vehicle, request.status());
        try {
            TrackingDevice saved = trackingDeviceRepository.saveAndFlush(device);
            return TrackingDeviceResponse.from(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new TrackingDeviceConflictException(
                    "Tracking device identifier or vehicle link conflicts with an existing record"
            );
        }
    }

    @Transactional
    public TrackingDeviceResponse attachVehicle(Long deviceId, AttachVehicleRequest request) {
        TrackingDevice device = trackingDeviceRepository.findByIdWithVehicle(deviceId)
                .orElseThrow(() -> new TrackingDeviceNotFoundException("Tracking device not found with id: " + deviceId));

        Long vehicleId = request != null ? request.vehicleId() : null;
        if (vehicleId == null) {
            device.attachVehicle(null);
            return TrackingDeviceResponse.from(trackingDeviceRepository.saveAndFlush(device));
        }

        Vehicle vehicle = vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new VehicleNotFoundException(vehicleId));

        if (trackingDeviceRepository.existsByVehicleIdAndIdNot(vehicleId, deviceId)) {
            throw new TrackingDeviceConflictException(
                    "Vehicle '" + vehicle.getRegistrationNumber() + "' already has another tracking device attached"
            );
        }

        device.attachVehicle(vehicle);
        try {
            return TrackingDeviceResponse.from(trackingDeviceRepository.saveAndFlush(device));
        } catch (DataIntegrityViolationException ex) {
            throw new TrackingDeviceConflictException(
                    "Vehicle '" + vehicle.getRegistrationNumber() + "' already has another tracking device attached"
            );
        }
    }

    @Transactional
    public TrackingDeviceResponse updateStatus(Long deviceId, TrackingDeviceStatusRequest request) {
        TrackingDevice device = trackingDeviceRepository.findByIdWithVehicle(deviceId)
                .orElseThrow(() -> new TrackingDeviceNotFoundException("Tracking device not found with id: " + deviceId));

        device.setStatus(request.status());
        return TrackingDeviceResponse.from(trackingDeviceRepository.saveAndFlush(device));
    }
}
