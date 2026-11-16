package dev.thilanka.site_ready.entity;

import jakarta.persistence.*;
import lombok.*;

/** Single-row (id = 1) admin-configurable limits for File Exchange. */
@Entity
@Table(name = "file_exchange_settings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class FileExchangeSettings {

    public static final int ID = 1;

    @Id
    private int id;

    @Column(name = "max_files", nullable = false)
    private int maxFiles;

    @Column(name = "retention_days", nullable = false)
    private int retentionDays;

    @Column(name = "max_file_size_gb", nullable = false)
    private int maxFileSizeGb;
}
