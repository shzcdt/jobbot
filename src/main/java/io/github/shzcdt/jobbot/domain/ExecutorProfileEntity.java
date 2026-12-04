package io.github.shzcdt.jobbot.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "executor_profiles")
public class ExecutorProfileEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "executor_id", nullable = false, unique = true,
            foreignKey = @ForeignKey(name = "fk_executor_profiles_executor"))
    private UserEntity executor;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    protected ExecutorProfileEntity() {
        // JPA
    }

    public ExecutorProfileEntity(UserEntity executor, String name, String description) {
        this.executor = executor;
        this.name = name;
        this.description = description;
    }

    public Long getId() {
        return id;
    }

    public UserEntity getExecutor() {
        return executor;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
