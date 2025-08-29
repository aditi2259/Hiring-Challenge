package com.example.hiringchallenge.service;

import com.example.hiringchallenge.dto.WebhookRequest;
import com.example.hiringchallenge.dto.WebhookResponse;
import com.example.hiringchallenge.dto.SolutionRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

@Service
public class WebhookService {

    private static final Logger logger = LoggerFactory.getLogger(WebhookService.class);
    private final RestTemplate restTemplate = new RestTemplate();

    private static final String GENERATE_WEBHOOK_URL = "https://bfhldevapigw.healthrx.co.in/hiring/generateWebhook/JAVA";

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationStartup() {
        try {
            WebhookRequest request = new WebhookRequest("John Doe", "REG12347", "john@example.com");
            HttpEntity<WebhookRequest> requestEntity = new HttpEntity<>(request);

            logger.info("Sending request to generate webhook...");
            ResponseEntity<WebhookResponse> responseEntity = restTemplate.postForEntity(GENERATE_WEBHOOK_URL, requestEntity, WebhookResponse.class);
            WebhookResponse webhookResponse = responseEntity.getBody();

            if (webhookResponse != null && webhookResponse.getWebhook() != null && webhookResponse.getAccessToken() != null) {
                logger.info("Webhook generated successfully!");
                logger.info("Webhook URL: {}", webhookResponse.getWebhook());
                
                solveAndSubmit(webhookResponse, request.getRegNo());
            } else {
                logger.error("Failed to generate webhook. Response was empty or invalid.");
            }
        } catch (Exception e) {
            logger.error("An error occurred during the webhook generation process.", e);
        }
    }
    
    private void solveAndSubmit(WebhookResponse webhookResponse, String regNo) {
        try {
            int regNumber = Integer.parseInt(regNo.substring(regNo.length() - 2));
            String finalQuery;

            if (regNumber % 2 != 0) {
                logger.info("Registration number is odd. Solving Question 1.");
                finalQuery = "WITH RankedPrescriptions AS ( " +
                             "SELECT p.patientId, p.patientName, pr.drugName, pr.prescribedOn, " +
                             "ROW_NUMBER() OVER(PARTITION BY p.patientId ORDER BY pr.prescribedOn DESC) as rn " +
                             "FROM Patients p JOIN Prescriptions pr ON p.patientId = pr.patientId " +
                             "WHERE p.gender = 'F' AND p.age > 50 " +
                             ") " +
                             "SELECT patientId, patientName, drugName, prescribedOn " +
                             "FROM RankedPrescriptions " +
                             "WHERE rn = 1;";
            } else {
                logger.info("Registration number is even. Solving Question 2.");
                finalQuery = "WITH DoctorPatientCounts AS ( " +
                             "SELECT d.doctorId, d.doctorName, COUNT(DISTINCT a.patientId) as unique_patient_count " +
                             "FROM Doctors d " +
                             "JOIN Appointments a ON d.doctorId = a.doctorId " +
                             "GROUP BY d.doctorId, d.doctorName " +
                             "HAVING COUNT(DISTINCT a.patientId) > 10 " +
                             "), " +
                             "RankedDoctors AS ( " +
                             "SELECT doctorId, doctorName, unique_patient_count, " +
                             "ROW_NUMBER() OVER(ORDER BY unique_patient_count DESC) as rn " +
                             "FROM DoctorPatientCounts " +
                             ") " +
                             "SELECT doctorId, doctorName, unique_patient_count " +
                             "FROM RankedDoctors " +
                             "WHERE rn <= 5;";
            }
            logger.info("Final SQL Query: {}", finalQuery);

            SolutionRequest solutionRequest = new SolutionRequest(finalQuery);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("Authorization", webhookResponse.getAccessToken());

            HttpEntity<SolutionRequest> solutionEntity = new HttpEntity<>(solutionRequest, headers);

            logger.info("Submitting the solution to webhook URL: {}", webhookResponse.getWebhook());
            ResponseEntity<String> submissionResponse = restTemplate.exchange(
                webhookResponse.getWebhook(),
                HttpMethod.POST,
                solutionEntity,
                String.class
            );

            if (submissionResponse.getStatusCode().is2xxSuccessful()) {
                logger.info("Solution submitted successfully! Response: {}", submissionResponse.getBody());
            } else {
                logger.error("Failed to submit solution. Status: {}, Body: {}", submissionResponse.getStatusCode(), submissionResponse.getBody());
            }

        } catch (NumberFormatException e) {
            logger.error("Could not parse registration number.", e);
        } catch (Exception e) {
            logger.error("An error occurred while solving or submitting the solution.", e);
        }
    }
}