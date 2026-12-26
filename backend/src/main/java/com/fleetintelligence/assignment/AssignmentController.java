package com.fleetintelligence.assignment;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
public class AssignmentController {

    private final AssignmentService assignmentService;

    public AssignmentController(AssignmentService assignmentService) {
        this.assignmentService = assignmentService;
    }

    @GetMapping("/api/assignments")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER', 'DRIVER')")
    public ResponseEntity<List<AssignmentResponse>> listAssignments(
            @RequestParam(required = false) AssignmentStatus status,
            Authentication authentication
    ) {
        return ResponseEntity.ok(assignmentService.listAssignments(status, authentication));
    }

    @GetMapping("/api/assignments/{id}")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER', 'DRIVER')")
    public ResponseEntity<AssignmentResponse> getAssignment(
            @PathVariable Long id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(assignmentService.getAssignment(id, authentication));
    }

    @PostMapping("/api/assignments")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<AssignmentResponse> createAssignment(
            @Valid @RequestBody CreateAssignmentRequest request
    ) {
        AssignmentResponse created = assignmentService.createAssignment(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PatchMapping("/api/assignments/{id}/end")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<AssignmentResponse> endAssignment(@PathVariable Long id) {
        return ResponseEntity.ok(assignmentService.endAssignment(id));
    }

    @GetMapping("/api/drivers/me/assignment")
    @PreAuthorize("hasRole('DRIVER')")
    public ResponseEntity<AssignmentResponse> getMyActiveAssignment(Authentication authentication) {
        return assignmentService.getCurrentDriverAssignment(authentication)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/api/vehicles/{id}/assignment-history")
    @PreAuthorize("hasAnyRole('MANAGER', 'VIEWER')")
    public ResponseEntity<List<AssignmentResponse>> getVehicleAssignmentHistory(@PathVariable Long id) {
        return ResponseEntity.ok(assignmentService.getVehicleAssignmentHistory(id));
    }
}
