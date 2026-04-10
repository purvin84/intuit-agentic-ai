package com.intuit.marketing.trends.infra.stacks;

import software.amazon.awscdk.Stack;
import software.amazon.awscdk.StackProps;
import software.amazon.awscdk.services.cloudwatch.*;
import software.amazon.awscdk.services.cloudwatch.actions.SnsAction;
import software.amazon.awscdk.services.sns.Topic;
import software.constructs.Construct;

import java.util.List;
import java.util.Map;

public class MonitoringStack extends Stack {

    public MonitoringStack(Construct scope, String id, StackProps props,
                           ComputeStack computeStack) {
        super(scope, id, props);

        // SNS Topic for alerts
        Topic alertTopic = Topic.Builder.create(this, "TrendAlertTopic")
                .topicName("trend-intelligence-alerts")
                .build();

        // Lambda error alarm
        Alarm lambdaErrorAlarm = Alarm.Builder.create(this, "LambdaErrorAlarm")
                .alarmName("trend-agent-errors")
                .alarmDescription("Trend Agent Lambda function errors")
                .metric(computeStack.getTrendAgentLambda().metricErrors(MetricOptions.builder()
                        .period(software.amazon.awscdk.Duration.minutes(5))
                        .statistic("Sum")
                        .build()))
                .threshold(5)
                .evaluationPeriods(1)
                .comparisonOperator(ComparisonOperator.GREATER_THAN_OR_EQUAL_TO_THRESHOLD)
                .treatMissingData(TreatMissingData.NOT_BREACHING)
                .build();

        lambdaErrorAlarm.addAlarmAction(new SnsAction(alertTopic));

        // Lambda duration alarm
        Alarm lambdaDurationAlarm = Alarm.Builder.create(this, "LambdaDurationAlarm")
                .alarmName("trend-agent-duration")
                .alarmDescription("Trend Agent Lambda function running too long")
                .metric(computeStack.getTrendAgentLambda().metricDuration(MetricOptions.builder()
                        .period(software.amazon.awscdk.Duration.minutes(5))
                        .statistic("Average")
                        .build()))
                .threshold(600000) // 10 minutes
                .evaluationPeriods(1)
                .comparisonOperator(ComparisonOperator.GREATER_THAN_OR_EQUAL_TO_THRESHOLD)
                .build();

        lambdaDurationAlarm.addAlarmAction(new SnsAction(alertTopic));

        // Dashboard
        Dashboard dashboard = Dashboard.Builder.create(this, "TrendDashboard")
                .dashboardName("TrendIntelligence")
                .build();

        dashboard.addWidgets(
                TextWidget.Builder.create()
                        .markdown("# Trend Intelligence Platform - Operations Dashboard")
                        .width(24)
                        .height(1)
                        .build()
        );

        dashboard.addWidgets(
                GraphWidget.Builder.create()
                        .title("Lambda Invocations & Errors")
                        .left(List.of(
                                computeStack.getTrendAgentLambda().metricInvocations(
                                        MetricOptions.builder().period(software.amazon.awscdk.Duration.minutes(5)).build()),
                                computeStack.getTrendAgentLambda().metricErrors(
                                        MetricOptions.builder().period(software.amazon.awscdk.Duration.minutes(5)).build())
                        ))
                        .width(12)
                        .height(6)
                        .build(),
                GraphWidget.Builder.create()
                        .title("Lambda Duration")
                        .left(List.of(
                                computeStack.getTrendAgentLambda().metricDuration(
                                        MetricOptions.builder().period(software.amazon.awscdk.Duration.minutes(5)).build())
                        ))
                        .width(12)
                        .height(6)
                        .build()
        );

        // Custom metrics for trend tracking
        dashboard.addWidgets(
                SingleValueWidget.Builder.create()
                        .title("Total Trends Identified")
                        .metrics(List.of(Metric.Builder.create()
                                .namespace("TrendIntelligence")
                                .metricName("TrendsIdentified")
                                .period(software.amazon.awscdk.Duration.hours(1))
                                .statistic("Sum")
                                .build()))
                        .width(6)
                        .height(4)
                        .build(),
                SingleValueWidget.Builder.create()
                        .title("Pages Crawled")
                        .metrics(List.of(Metric.Builder.create()
                                .namespace("TrendIntelligence")
                                .metricName("PagesCrawled")
                                .period(software.amazon.awscdk.Duration.hours(1))
                                .statistic("Sum")
                                .build()))
                        .width(6)
                        .height(4)
                        .build(),
                SingleValueWidget.Builder.create()
                        .title("Embeddings Generated")
                        .metrics(List.of(Metric.Builder.create()
                                .namespace("TrendIntelligence")
                                .metricName("EmbeddingsGenerated")
                                .period(software.amazon.awscdk.Duration.hours(1))
                                .statistic("Sum")
                                .build()))
                        .width(6)
                        .height(4)
                        .build(),
                SingleValueWidget.Builder.create()
                        .title("Insights Generated")
                        .metrics(List.of(Metric.Builder.create()
                                .namespace("TrendIntelligence")
                                .metricName("InsightsGenerated")
                                .period(software.amazon.awscdk.Duration.hours(1))
                                .statistic("Sum")
                                .build()))
                        .width(6)
                        .height(4)
                        .build()
        );
    }
}
