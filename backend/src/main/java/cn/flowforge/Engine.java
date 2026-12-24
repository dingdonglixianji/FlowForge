package cn.flowforge;

import javax.sql.DataSource;
import org.flowable.engine.ProcessEngine;
import org.flowable.spring.SpringProcessEngineConfiguration;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration
class Engine {
    @Bean(destroyMethod="close")
    @DependsOnDatabaseInitialization
    ProcessEngine processEngine(DataSource source,PlatformTransactionManager tx) throws java.sql.SQLException {
        var config=new SpringProcessEngineConfiguration();
        // MySQL metadata with a null catalog may match another database's ACT_* tables.
        try(var connection=source.getConnection()){
            config.setDatabaseCatalog(connection.getCatalog());
        }
        config.setDataSource(source);
        config.setTransactionManager(tx);
        config.setDatabaseSchemaUpdate("true");
        config.setAsyncExecutorActivate(false);
        return config.buildProcessEngine();
    }
}
