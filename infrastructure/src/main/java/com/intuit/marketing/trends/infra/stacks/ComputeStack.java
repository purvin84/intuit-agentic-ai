package com.intuit.marketing.trends.infra.stacks;

import software.amazon.awscdk.Stack;
import software.amazon.awscdk.StackProps;
import software.amazon.awscdk.services.ec2.Peer;
import software.amazon.awscdk.services.ec2.Port;
import software.amazon.awscdk.services.ec2.SecurityGroup;
import software.amazon.awscdk.services.ec2.SubnetSelection;
import software.amazon.awscdk.services.ec2.SubnetType;
import software.amazon.awscdk.services.ecr.assets.DockerImageAsset;
import software.amazon.awscdk.services.ecs.*;
import software.amazon.awscdk.services.ecs.patterns.ApplicationLoadBalancedFargateService;
import software.amazon.awscdk.services.events.Rule;
import software.amazon.awscdk.services.events.Schedule;
import software.amazon.awscdk.services.events.targets.LambdaFunction;
import software.amazon.awscdk.services.iam.*;
import software.amazon.awscdk.services.lambda.Code;
import software.amazon.awscdk.services.lambda.Function;
import software.amazon.awscdk.services.lambda.Runtime;
import software.amazon.awscdk.services.lambda.eventsources.SqsEventSource;
import software.constructs.Construct;

import java.util.List;
import java.util.Map;

public class ComputeStack extends Stack {

    private final Function trendAgentLambda;
    private final ApplicationLoadBalancedFargateService controllerService;
    private final ApplicationLoadBalancedFargateService insightsApiService;

    public ComputeStack(Construct scope, String id, StackProps props,
                        NetworkStack networkStack, StorageStack storageStack) {
        super(scope, id, props);

        // ECS Cluster
        Cluster cluster = Cluster.Builder.create(this, "TrendCluster")
                .clusterName("trend-intelligence")
                .vpc(networkStack.getVpc())
                .containerInsights(true)
                .build();

        // IAM Role for ECS tasks
        Role ecsTaskRole = Role.Builder.create(this, "EcsTaskRole")
                .assumedBy(new ServicePrincipal("ecs-tasks.amazonaws.com"))
                .managedPolicies(List.of(
                        ManagedPolicy.fromAwsManagedPolicyName("AmazonDynamoDBFullAccess"),
                        ManagedPolicy.fromAwsManagedPolicyName("AmazonS3FullAccess"),
                        ManagedPolicy.fromAwsManagedPolicyName("AmazonSQSFullAccess"),
                        ManagedPolicy.fromAwsManagedPolicyName("AmazonBedrockFullAccess")
                ))
                .build();

        // Controller Service (ECS Fargate)
        FargateTaskDefinition controllerTaskDef = FargateTaskDefinition.Builder
                .create(this, "ControllerTaskDef")
                .cpu(512)
                .memoryLimitMiB(1024)
                .taskRole(ecsTaskRole)
                .build();

        controllerTaskDef.addContainer("controller", ContainerDefinitionOptions.builder()
                .image(ContainerImage.fromRegistry("trend-intelligence/controller:latest"))
                .portMappings(List.of(PortMapping.builder().containerPort(8080).build()))
                .environment(Map.of(
                        "AWS_REGION", Stack.of(this).getRegion(),
                        "SQS_CRAWLJOB_QUEUE_URL", storageStack.getCrawlJobQueue().getQueueUrl()
                ))
                .logging(LogDriver.awsLogs(AwsLogDriverProps.builder()
                        .streamPrefix("controller")
                        .build()))
                .build());

        this.controllerService = ApplicationLoadBalancedFargateService.Builder
                .create(this, "ControllerService")
                .serviceName("trend-controller")
                .cluster(cluster)
                .taskDefinition(controllerTaskDef)
                .desiredCount(1)
                .publicLoadBalancer(false)
                .build();

        // Insights API Service (ECS Fargate)
        FargateTaskDefinition insightsTaskDef = FargateTaskDefinition.Builder
                .create(this, "InsightsTaskDef")
                .cpu(512)
                .memoryLimitMiB(1024)
                .taskRole(ecsTaskRole)
                .build();

        insightsTaskDef.addContainer("insights-api", ContainerDefinitionOptions.builder()
                .image(ContainerImage.fromRegistry("trend-intelligence/insights-api:latest"))
                .portMappings(List.of(PortMapping.builder().containerPort(8081).build()))
                .environment(Map.of(
                        "AWS_REGION", Stack.of(this).getRegion()
                ))
                .logging(LogDriver.awsLogs(AwsLogDriverProps.builder()
                        .streamPrefix("insights-api")
                        .build()))
                .build());

        this.insightsApiService = ApplicationLoadBalancedFargateService.Builder
                .create(this, "InsightsApiService")
                .serviceName("trend-insights-api")
                .cluster(cluster)
                .taskDefinition(insightsTaskDef)
                .desiredCount(2)
                .publicLoadBalancer(true)
                .build();

        // Lambda: AI Agent
        Role lambdaRole = Role.Builder.create(this, "AgentLambdaRole")
                .assumedBy(new ServicePrincipal("lambda.amazonaws.com"))
                .managedPolicies(List.of(
                        ManagedPolicy.fromAwsManagedPolicyName("service-role/AWSLambdaBasicExecutionRole"),
                        ManagedPolicy.fromAwsManagedPolicyName("AmazonDynamoDBFullAccess"),
                        ManagedPolicy.fromAwsManagedPolicyName("AmazonS3FullAccess"),
                        ManagedPolicy.fromAwsManagedPolicyName("AmazonSQSFullAccess"),
                        ManagedPolicy.fromAwsManagedPolicyName("AmazonBedrockFullAccess")
                ))
                .build();

        this.trendAgentLambda = Function.Builder.create(this, "TrendAgentLambda")
                .functionName("trend-agent")
                .runtime(Runtime.JAVA_21)
                .code(Code.fromAsset("../trend-agent/target/trend-agent-1.0.0-SNAPSHOT.jar"))
                .handler("com.intuit.marketing.trends.agent.TrendAgentHandler::handleRequest")
                .memorySize(2048)
                .timeout(software.amazon.awscdk.Duration.minutes(15))
                .role(lambdaRole)
                .environment(Map.of(
                        "AWS_REGION", Stack.of(this).getRegion()
                ))
                .build();

        // SQS -> Lambda trigger
        trendAgentLambda.addEventSource(SqsEventSource.Builder.create(storageStack.getCrawlJobQueue())
                .batchSize(1)
                .build());

        // EventBridge: Trigger controller every 15 minutes
        Rule.Builder.create(this, "CrawlScheduleRule")
                .ruleName("trend-crawl-schedule")
                .schedule(Schedule.rate(software.amazon.awscdk.Duration.minutes(15)))
                .build();
    }

    public Function getTrendAgentLambda() { return trendAgentLambda; }
    public ApplicationLoadBalancedFargateService getControllerService() { return controllerService; }
    public ApplicationLoadBalancedFargateService getInsightsApiService() { return insightsApiService; }
}
