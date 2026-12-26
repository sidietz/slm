package de.oberamsystems.slm.controller;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import de.oberamsystems.slm.model.CarRepository;
import de.oberamsystems.slm.model.ContractRepository;
import de.oberamsystems.slm.model.CourseRepository;
import de.oberamsystems.slm.model.DoctorRepository;
import de.oberamsystems.slm.model.DocumentCategory;
import de.oberamsystems.slm.model.HumanRepository;
import de.oberamsystems.slm.model.Job;
import de.oberamsystems.slm.model.VaultDocument;
import de.oberamsystems.slm.model.VaultTaggingJob;
import de.oberamsystems.slm.service.VaultDocumentStorageService;
import de.oberamsystems.slm.service.job.JobExecutionService;
import de.oberamsystems.slm.util.CourseComparator;

@Controller
@RequestMapping("/documents")
public class DocumentVaultController {

	private final VaultDocumentStorageService storageService;
	private final JobExecutionService jobExecutionService;
	private final ContractRepository contractRepo;
	private final CarRepository carRepo;
	private final DoctorRepository doctorRepo;
	private final CourseRepository courseRepo;
	private final HumanRepository humanRepo;

	public DocumentVaultController(
			VaultDocumentStorageService storageService,
			JobExecutionService jobExecutionService,
			ContractRepository contractRepo,
			CarRepository carRepo,
			DoctorRepository doctorRepo,
			CourseRepository courseRepo,
			HumanRepository humanRepo) {
		this.storageService = storageService;
		this.jobExecutionService = jobExecutionService;
		this.contractRepo = contractRepo;
		this.carRepo = carRepo;
		this.doctorRepo = doctorRepo;
		this.courseRepo = courseRepo;
		this.humanRepo = humanRepo;
	}

	@GetMapping
	public String listDocuments(
			@RequestParam(required = false) @Nullable DocumentCategory category,
			@RequestParam(required = false) @Nullable String q,
			@RequestParam(required = false) @Nullable String expiry,
			Model model) {
		List<VaultDocument> docs = storageService.listDocuments(category, q, expiry);
		List<VaultDocument> expiring = storageService.findExpiringDocuments(null);

		model.addAttribute("documents", docs);
		model.addAttribute("expiringDocuments", expiring);
		model.addAttribute("categories", DocumentCategory.values());
		model.addAttribute("selectedCategory", category);
		model.addAttribute("searchQuery", q != null ? q : "");
		model.addAttribute("expiryFilter", expiry != null ? expiry : "");
		model.addAttribute("jobsSnapshot", jobExecutionService.getQueueSnapshot(VaultTaggingJob.JOB_TYPE, null));

		model.addAttribute("contracts", contractRepo.findAll(Sort.by(Sort.Direction.ASC, "title")));
		model.addAttribute("cars", carRepo.findAll(Sort.by(Sort.Direction.ASC, "name")));
		model.addAttribute("doctors", doctorRepo.findAll(Sort.by(Sort.Direction.ASC, "lastname")));
		model.addAttribute("courses", courseRepo.findAll().stream().sorted(CourseComparator.INSTANCE).toList());
		model.addAttribute("humans", humanRepo.findAll(Sort.by(Sort.Direction.ASC, "lastname", "firstname")));
		return "documents";
	}

	@PostMapping("/upload")
	public String uploadDocument(
			@RequestParam("file") MultipartFile file,
			@RequestParam(required = false) @Nullable String title,
			@RequestParam(required = false) @Nullable DocumentCategory category,
			@RequestParam(required = false) @Nullable LocalDate documentDate,
			@RequestParam(required = false) @Nullable LocalDate expiryDate,
			@RequestParam(required = false, defaultValue = "30") int reminderDaysBefore,
			@RequestParam(required = false) @Nullable String issuer,
			@RequestParam(required = false) @Nullable String tags,
			@RequestParam(required = false) @Nullable String notes,
			@RequestParam(required = false) @Nullable Long contractId,
			@RequestParam(required = false) @Nullable Long carId,
			@RequestParam(required = false) @Nullable Long doctorId,
			@RequestParam(required = false) @Nullable Long courseId,
			@RequestParam(required = false) @Nullable Long humanId,
			@RequestParam(required = false, defaultValue = "false") boolean autoTag,
			RedirectAttributes redirectAttributes) {
		try {
			VaultDocument saved = storageService.store(
					file, title, category, documentDate, expiryDate, reminderDaysBefore,
					issuer, tags, notes, contractId, carId, doctorId, null, courseId, humanId);
			if (autoTag) {
				VaultTaggingJob job = new VaultTaggingJob();
				job.setVaultDocument(saved);
				job.setUseAi(true);
				job.setQueueName(Job.QUEUE_LLM);
				job.setTitle("Auto-tag: " + saved.getTitle());
				jobExecutionService.enqueue(job);
				redirectAttributes.addFlashAttribute("successMessage",
						"Document '" + saved.getTitle() + "' uploaded and queued for OCR/AI auto-tagging.");
			} else {
				redirectAttributes.addFlashAttribute("successMessage",
						"Document '" + saved.getTitle() + "' uploaded to vault.");
			}
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/documents";
	}

	@PostMapping("/{id}/auto-tag")
	public String triggerAutoTag(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
		try {
			VaultDocument doc = storageService.getDocument(id);
			VaultTaggingJob job = new VaultTaggingJob();
			job.setVaultDocument(doc);
			job.setUseAi(true);
			job.setQueueName(Job.QUEUE_LLM);
			job.setTitle("Auto-tag: " + doc.getTitle());
			jobExecutionService.enqueue(job);
			redirectAttributes.addFlashAttribute("successMessage",
					"Queued OCR/AI auto-tagging job for '" + doc.getTitle() + "'.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/documents";
	}

	@PostMapping("/{id}/edit")
	public String editDocument(
			@PathVariable UUID id,
			@RequestParam String title,
			@RequestParam DocumentCategory category,
			@RequestParam(required = false) @Nullable LocalDate documentDate,
			@RequestParam(required = false) @Nullable LocalDate expiryDate,
			@RequestParam(required = false, defaultValue = "30") int reminderDaysBefore,
			@RequestParam(required = false) @Nullable String issuer,
			@RequestParam(required = false) @Nullable String tags,
			@RequestParam(required = false) @Nullable String notes,
			RedirectAttributes redirectAttributes) {
		try {
			storageService.updateMetadata(id, title, category, documentDate, expiryDate,
					reminderDaysBefore, issuer, tags, notes);
			redirectAttributes.addFlashAttribute("successMessage", "Document metadata updated.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/documents";
	}

	@GetMapping("/{id}/download")
	public ResponseEntity<byte[]> downloadDocument(
			@PathVariable UUID id,
			@RequestParam(required = false, defaultValue = "true") boolean inline) throws Exception {
		VaultDocument doc = storageService.getDocument(id);
		byte[] bytes = storageService.loadBytes(doc);
		MediaType mediaType;
		try {
			mediaType = MediaType.parseMediaType(doc.getContentType());
		} catch (Exception ex) {
			mediaType = MediaType.APPLICATION_OCTET_STREAM;
		}
		ContentDisposition disp = (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
				.filename(doc.getOriginalFilename())
				.build();
		return ResponseEntity.ok()
				.contentType(mediaType)
				.header(HttpHeaders.CONTENT_DISPOSITION, disp.toString())
				.body(bytes);
	}

	@PostMapping("/{id}/delete")
	public String deleteDocument(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
		try {
			storageService.deleteDocument(id);
			redirectAttributes.addFlashAttribute("successMessage", "Document removed from vault.");
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/documents";
	}
}
