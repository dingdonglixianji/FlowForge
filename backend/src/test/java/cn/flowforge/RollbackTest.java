package cn.flowforge;

import org.flowable.engine.ProcessEngine;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class RollbackTest {
    @Autowired JdbcTemplate db;
    @Autowired PlatformTransactionManager tx;
    @Autowired ProcessEngine engine;

    @Test void engineSharesBusinessTransaction() {
        var repo = engine.getRepositoryService();
        var runtime = engine.getRuntimeService();
        var tasks = engine.getTaskService();
        var deployment = repo.createDeployment().tenantId("probe").addString("probe.bpmn20.xml","""
            <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" targetNamespace="probe">
              <process id="probe" isExecutable="true">
                <startEvent id="start"/>
                <sequenceFlow id="a" sourceRef="start" targetRef="check"/>
                <userTask id="check" name="核验"/>
                <sequenceFlow id="b" sourceRef="check" targetRef="end"/>
                <endEvent id="end"/>
              </process>
            </definitions>
            """).deploy();
        try {
            var id = new TransactionTemplate(tx).execute(status -> {
                db.update("insert into schema_marker values(2,2)");
                var instance = runtime.startProcessInstanceByKeyAndTenantId("probe","probe");
                var key = instance.getId();
                assertEquals(1,tasks.createTaskQuery().processInstanceId(key).taskTenantId("probe").count());
                assertEquals(0,tasks.createTaskQuery().processInstanceId(key).taskTenantId("other").count());
                status.setRollbackOnly();
                return key;
            });
            assertEquals(0,db.queryForObject("select count(*) from schema_marker where id=2",Integer.class));
            assertEquals(0,runtime.createProcessInstanceQuery().processInstanceId(id).count());
            assertEquals(0,tasks.createTaskQuery().processInstanceId(id).count());
        } finally {
            repo.deleteDeployment(deployment.getId(),true);
        }
    }
}
