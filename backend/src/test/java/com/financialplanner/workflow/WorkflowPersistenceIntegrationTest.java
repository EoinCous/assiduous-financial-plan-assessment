package com.financialplanner.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.financialplanner.organisation.Organisation;
import com.financialplanner.organisation.OrganisationAuthorizationService;
import com.financialplanner.organisation.OrganisationMember;
import com.financialplanner.organisation.OrganisationMemberRepository;
import com.financialplanner.organisation.OrganisationRepository;
import com.financialplanner.organisation.OrganisationRole;
import jakarta.persistence.EntityManager;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({
    WorkflowApplicationService.class,
    WorkflowTransitionService.class,
    OrganisationAuthorizationService.class
})
class WorkflowPersistenceIntegrationTest {

    @Autowired
    private OrganisationRepository organisationRepository;

    @Autowired
    private WorkflowRepository workflowRepository;

    @Autowired
    private WorkflowStageRepository workflowStageRepository;

    @Autowired
    private OrganisationMemberRepository organisationMemberRepository;

    @Autowired
    private WorkflowApplicationService workflowApplicationService;

    @Autowired
    private EntityManager entityManager;

    @Test
    void workflowAndStagesAreOnlyFoundInTheirOrganisationScope() {
        Organisation organisationA = createOrganisation("Tenant A");
        Organisation organisationB = createOrganisation("Tenant B");
        Workflow workflow = workflowRepository.save(
                Workflow.create(organisationA.getId(), "Plan A", UUID.randomUUID()));
        workflowStageRepository.saveAll(WorkflowStage.initialStages(workflow));
        entityManager.flush();

        assertThat(workflowRepository.findByIdAndOrganisationId(workflow.getId(), organisationA.getId()))
                .isPresent();
        assertThat(workflowRepository.findByIdAndOrganisationId(workflow.getId(), organisationB.getId()))
                .isEmpty();

        WorkflowStage stage = workflowStageRepository
                .findAllByOrganisationIdAndWorkflowIdOrderBySequenceOrderAsc(
                        organisationA.getId(),
                        workflow.getId())
                .get(0);
        assertThat(workflowStageRepository.findByIdAndOrganisationIdAndWorkflowId(
                stage.getId(),
                organisationA.getId(),
                workflow.getId())).isPresent();
        assertThat(workflowStageRepository.findByIdAndOrganisationIdAndWorkflowId(
                stage.getId(),
                organisationB.getId(),
                workflow.getId())).isEmpty();
        assertThat(workflowStageRepository.findAllByOrganisationIdAndWorkflowIdOrderBySequenceOrderAsc(
                organisationB.getId(),
                workflow.getId())).isEmpty();
    }

    @Test
    void databaseRejectsAStageWhoseOrganisationDoesNotOwnItsWorkflow() {
        Organisation organisationA = createOrganisation("Tenant A");
        Organisation organisationB = createOrganisation("Tenant B");
        Workflow workflow = workflowRepository.save(
                Workflow.create(organisationA.getId(), "Plan A", UUID.randomUUID()));
        entityManager.flush();

        workflowStageRepository.save(WorkflowStage.create(
                workflow.getId(),
                organisationB.getId(),
                WorkflowStageType.DOCUMENT_INGESTION,
                WorkflowStageStatus.READY));

        assertThatThrownBy(entityManager::flush)
                .hasRootCauseInstanceOf(SQLException.class);
    }

    @Test
    void applicationServicePersistsTransitionsAndHidesWorkflowsOutsideTheOrganisation() {
        Organisation organisationA = createOrganisation("Tenant A");
        Organisation organisationB = createOrganisation("Tenant B");
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        organisationMemberRepository.save(
                OrganisationMember.join(organisationA.getId(), userA, OrganisationRole.OWNER));
        organisationMemberRepository.save(
                OrganisationMember.join(organisationB.getId(), userB, OrganisationRole.OWNER));

        Workflow workflow = workflowApplicationService.createWorkflow(
                organisationA.getId(),
                userA,
                "Application service plan");
        WorkflowStage firstStage = workflowStageRepository
                .findAllByOrganisationIdAndWorkflowIdOrderBySequenceOrderAsc(
                        organisationA.getId(),
                        workflow.getId())
                .get(0);

        assertThat(workflowApplicationService.transitionStage(
                organisationA.getId(),
                userA,
                workflow.getId(),
                firstStage.getId(),
                WorkflowStageStatus.IN_PROGRESS)).isEqualTo(WorkflowStatus.IN_PROGRESS);
        assertThatThrownBy(() -> workflowApplicationService.transitionStage(
                organisationB.getId(),
                userB,
                workflow.getId(),
                firstStage.getId(),
                WorkflowStageStatus.AWAITING_REVIEW))
                .isInstanceOf(WorkflowNotFoundException.class);
        assertThat(workflowRepository.findByIdAndOrganisationId(
                workflow.getId(),
                organisationB.getId())).isEmpty();
    }

    private Organisation createOrganisation(String name) {
        return organisationRepository.save(Organisation.create(name, UUID.randomUUID()));
    }
}
