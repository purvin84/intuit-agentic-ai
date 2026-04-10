package com.intuit.marketing.trends.infra;

import com.intuit.marketing.trends.infra.stacks.ComputeStack;
import com.intuit.marketing.trends.infra.stacks.MonitoringStack;
import com.intuit.marketing.trends.infra.stacks.NetworkStack;
import com.intuit.marketing.trends.infra.stacks.StorageStack;
import software.amazon.awscdk.App;
import software.amazon.awscdk.Environment;
import software.amazon.awscdk.StackProps;

public class InfraApp {

    public static void main(String[] args) {
        App app = new App();

        Environment env = Environment.builder()
                .account(System.getenv("CDK_DEFAULT_ACCOUNT"))
                .region(System.getenv("CDK_DEFAULT_REGION"))
                .build();

        StackProps stackProps = StackProps.builder()
                .env(env)
                .build();

        NetworkStack networkStack = new NetworkStack(app, "TrendIntelligenceNetwork", stackProps);
        StorageStack storageStack = new StorageStack(app, "TrendIntelligenceStorage", stackProps);
        ComputeStack computeStack = new ComputeStack(
                app, "TrendIntelligenceCompute", stackProps,
                networkStack, storageStack);
        new MonitoringStack(app, "TrendIntelligenceMonitoring", stackProps, computeStack);

        app.synth();
    }
}
