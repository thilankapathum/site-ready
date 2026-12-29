package dev.thilanka.site_ready.spec;

import dev.thilanka.site_ready.entity.Report;
import dev.thilanka.site_ready.entity.enums.ReportStatus;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class ReportSpecification {

    public static Specification<Report> filter(
            String siteId, String project, String rat,
            List<ReportStatus> statuses, List<UUID> engineerIds,
            UUID vendorId, UUID vendorCompanyId, Boolean pacIssued
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.isFalse(root.get("deleted")));
            if (pacIssued != null)
                predicates.add(cb.equal(root.get("pacIssued"), pacIssued));
            if (siteId != null && !siteId.isBlank())
                predicates.add(cb.like(cb.lower(root.get("siteId")), "%" + siteId.toLowerCase() + "%"));
            if (project != null && !project.isBlank())
                predicates.add(cb.equal(cb.lower(root.get("project")), project.toLowerCase().trim()));
            if (rat != null && !rat.isBlank())
                predicates.add(cb.like(cb.lower(root.get("rat")), "%" + rat.toLowerCase() + "%"));
            // Any-of match, e.g. "Approved (all)" = APPROVED + CONDITIONALLY_APPROVED
            if (statuses != null && !statuses.isEmpty())
                predicates.add(root.get("currentStatus").in(statuses));
            if (engineerIds != null && !engineerIds.isEmpty())
                predicates.add(root.get("assignedEngineer").get("id").in(engineerIds));
            if (vendorId != null)
                predicates.add(cb.equal(root.get("createdByVendor").get("id"), vendorId));
            if (vendorCompanyId != null)
                predicates.add(cb.equal(root.get("vendorCompany").get("id"), vendorCompanyId));
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    // For multiple engineerIds
    public static Specification<Report> filter(
            String siteId, String project, String rat,
            ReportStatus status, List<UUID> engineerIds, // ← List here
            UUID vendorId, UUID vendorCompanyId
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.isFalse(root.get("deleted")));

            if (siteId != null && !siteId.isBlank())
                predicates.add(cb.like(cb.lower(root.get("siteId")), "%" + siteId.toLowerCase() + "%"));
            if (project != null && !project.isBlank())
                predicates.add(cb.equal(cb.lower(root.get("project")), project.toLowerCase().trim()));
            if (rat != null && !rat.isBlank())
                predicates.add(cb.like(cb.lower(root.get("rat")), "%" + rat.toLowerCase() + "%"));
            if (status != null)
                predicates.add(cb.equal(root.get("currentStatus"), status));

            // Use IN clause for the list of engineer IDs
            if (engineerIds != null && !engineerIds.isEmpty()) {
                predicates.add(root.get("assignedEngineer").get("id").in(engineerIds));
            }

            if (vendorId != null)
                predicates.add(cb.equal(root.get("createdByVendor").get("id"), vendorId));
            if (vendorCompanyId != null)
                predicates.add(cb.equal(root.get("vendorCompany").get("id"), vendorCompanyId));

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
