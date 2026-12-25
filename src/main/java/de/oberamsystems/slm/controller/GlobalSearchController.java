package de.oberamsystems.slm.controller;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import de.oberamsystems.slm.service.GlobalSearchService;
import de.oberamsystems.slm.service.GlobalSearchService.SearchResponse;

@RestController
@RequestMapping("/search")
public class GlobalSearchController {

	private final GlobalSearchService searchService;

	public GlobalSearchController(GlobalSearchService searchService) {
		this.searchService = searchService;
	}

	@GetMapping("/api")
	public SearchResponse search(
			@RequestParam(name = "q", required = false) @Nullable String query,
			@RequestParam(name = "limit", defaultValue = "5") int limit) {
		return searchService.search(query, limit);
	}
}
