package com.jm.simpleorgchart.directory;

import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;

@RestController
@RequestMapping(value = "/api/directory/people", produces = MediaType.APPLICATION_JSON_VALUE)
@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
public class DirectoryController {
	private final DirectoryService service;
    private final com.jm.simpleorgchart.personprofile.ProfilePhotoService photos;
	public DirectoryController(DirectoryService service, com.jm.simpleorgchart.personprofile.ProfilePhotoService photos) { this.service = service; this.photos = photos; }

    @GetMapping(value="/{personId}/photo",produces=MediaType.IMAGE_JPEG_VALUE)
    @Operation(operationId="getDirectoryPersonPhoto")
    public org.springframework.http.ResponseEntity<byte[]> photo(@PathVariable UUID personId, org.springframework.web.context.request.WebRequest request) {
        return com.jm.simpleorgchart.personprofile.ProfilePhotoController.response(photos.directory(personId),request);
    }

	@GetMapping
	@Operation(operationId = "listDirectoryPeople")
	public DirectoryListResponse list(@RequestParam(defaultValue = "") String query,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
		return DirectoryListResponse.from(service.search(request(query, page, size)), page, size);
	}

	@GetMapping("/{personId}")
	@Operation(operationId = "getDirectoryPerson")
	public DirectoryPersonDetail get(@PathVariable UUID personId) {
		return service.get(personId).orElseThrow(DirectoryPersonUnavailableException::new);
	}

	@GetMapping("/{personId}/direct-reports")
	@Operation(operationId = "listDirectoryDirectReports")
	public DirectoryListResponse reports(@PathVariable UUID personId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
		DirectoryPageRequest request = request("", page, size);
		get(personId);
		return DirectoryListResponse.from(service.directReports(personId, request), page, size);
	}

	@GetMapping("/{personId}/peers")
	@Operation(operationId = "listDirectoryPeers")
	public DirectoryListResponse peers(@PathVariable UUID personId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
		DirectoryPageRequest request = request("", page, size);
		get(personId);
		return DirectoryListResponse.from(service.peers(personId, request), page, size);
	}

	private static DirectoryPageRequest request(String query, int page, int size) {
		if (page < 0 || size < 1 || size > 100 || (long)page * size > 10_000) throw new IllegalArgumentException();
		DirectoryPageRequest request = new DirectoryPageRequest(query, page * size, size);
		request.searchQuery();
		return request;
	}
}
