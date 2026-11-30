package com.axway.apim.adapter.apis;

import com.axway.apim.WiremockWrapper;
import com.axway.apim.adapter.APIManagerAdapter;
import com.axway.apim.adapter.client.apps.ClientAppFilter;
import com.axway.apim.adapter.jackson.QuotaRestrictionDeserializer;
import com.axway.apim.api.API;
import com.axway.apim.api.model.*;
import com.axway.apim.api.model.apps.ClientApplication;
import com.axway.apim.api.specification.APISpecification;
import com.axway.apim.api.specification.APISpecificationFactory;
import com.axway.apim.lib.CoreParameters;
import com.axway.apim.lib.error.AppException;
import com.axway.apim.lib.utils.Utils;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.FilterProvider;
import com.fasterxml.jackson.databind.ser.impl.SimpleBeanPropertyFilter;
import com.fasterxml.jackson.databind.ser.impl.SimpleFilterProvider;
import com.github.tomakehurst.wiremock.client.WireMock;
import org.testng.Assert;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class APIManagerAPIAdapterTest extends WiremockWrapper {

    private APIManagerAPIAdapter apiManagerAPIAdapter;
    private APIManagerAdapter apiManagerAdapter;
    private APIManagerOrganizationAdapter orgAdapter;

    @BeforeClass
    public void init() {
        try {
            initWiremock();
            CoreParameters coreParameters = new CoreParameters();
            coreParameters.setHostname("localhost");
            coreParameters.setUsername("apiadmin");
            coreParameters.setPassword(Utils.getEncryptedPassword());
            apiManagerAdapter = APIManagerAdapter.getInstance();
            apiManagerAPIAdapter = apiManagerAdapter.getApiAdapter();
            orgAdapter = apiManagerAdapter.getOrgAdapter();
        } catch (AppException e) {
            throw new RuntimeException(e);
        }
    }

    @AfterClass
    public void close() {
        apiManagerAdapter.deleteInstance();
        super.close();
    }

    @Test
    public void testUniqueAPIWithAPIPath() throws AppException {
        API noVHostAPI = createTestAPI("/api/v1/resource", null, null);
        API vhostAPI = createTestAPI("/api/v1/other", "api.customer.com", null);
        API anotherVHostAPI = createTestAPI("/api/v1/other", "otherapi.customer.com", null);
        List<API> testAPIs = new ArrayList<>();
        testAPIs.add(noVHostAPI);
        testAPIs.add(vhostAPI);
        testAPIs.add(anotherVHostAPI);

        APIFilter filter = new APIFilter.Builder().hasApiPath("/api/v1/resource").build();

        // Must return the default API (testAPI1) as we don't filter specifically for the V-Host
        API uniqueAPI = apiManagerAPIAdapter.getUniqueAPI(testAPIs, filter);
        Assert.assertEquals(uniqueAPI, noVHostAPI);
    }

    @Test
    public void testUniqueAPISamePathDiffQueryString() throws AppException {
        API queryVersionAPI = createTestAPI("/api/v1/resource", null, "1.0");
        API noQueryVersionAPI = createTestAPI("/api/v1/resource", null, null);
        API anotherQueryVersionAPI = createTestAPI("/api/v1/resource", null, "2.0");
        API nextTextAPI = createTestAPI("/api/v1/resource", "api.customer.com", "3.0");
        List<API> testAPIs = new ArrayList<>();
        testAPIs.add(queryVersionAPI);
        testAPIs.add(noQueryVersionAPI);
        testAPIs.add(anotherQueryVersionAPI);
        testAPIs.add(nextTextAPI);

        APIFilter filter = new APIFilter.Builder().hasApiPath("/api/v1/resource").build();

        // Must return testAPI2 as the default, because no queryStringVersion is given in the filter
        API uniqueAPI = apiManagerAPIAdapter.getUniqueAPI(testAPIs, filter);
        Assert.assertEquals(uniqueAPI, noQueryVersionAPI);
    }

    @Test
    public void testUniqueAPIVHostDefault() throws AppException {
        API queryVersionAPI = createTestAPI("/api/v1/resource", "api.customer.com", "1.0");
        API noQueryVersionAPI = createTestAPI("/api/v1/resource", "api.customer.com", null);
        API anotherQueryVersionAPI = createTestAPI("/api/v1/resource", null, "2.0");
        List<API> testAPIs = new ArrayList<>();
        testAPIs.add(queryVersionAPI);
        testAPIs.add(noQueryVersionAPI);
        testAPIs.add(anotherQueryVersionAPI);

        APIFilter filter = new APIFilter.Builder().hasApiPath("/api/v1/resource").hasVHost("api.customer.com").build();

        // Must return testAPI2 which is the default for the requested VHost as this API has not QueryVersion
        API uniqueAPI = apiManagerAPIAdapter.getUniqueAPI(testAPIs, filter);
        Assert.assertEquals(uniqueAPI, noQueryVersionAPI);
    }

    @Test(expectedExceptions = AppException.class, expectedExceptionsMessageRegExp = "No unique API found.*")
    public void testNoUniqueFoundWithQueryVersion() throws AppException {
        API testAPI1 = createTestAPI("/api/v1/resource", null, "1.0");
        API testAPI2 = createTestAPI("/api/v1/resource", null, "1.0");
        List<API> testAPIs = new ArrayList<>();
        testAPIs.add(testAPI1);
        testAPIs.add(testAPI2);

        APIFilter filter = new APIFilter.Builder().hasApiPath("/api/v1/resource").hasQueryStringVersion("1.0").build();

        // Must fail (throw an Exception) as the API is really not unique, even if we filter with the QueryVersion
        API uniqueAPI = apiManagerAPIAdapter.getUniqueAPI(testAPIs, filter);
        Assert.assertEquals(uniqueAPI, testAPI2);
    }

    @Test(expectedExceptions = AppException.class, expectedExceptionsMessageRegExp = "No unique API found.*")
    public void testNoUniqueFoundWithQueryVersionAndVHost() throws AppException {
        API testAPI1 = createTestAPI("/api/v1/resource", "host.customer.com", "1.0");
        API testAPI2 = createTestAPI("/api/v1/resource", "host.customer.com", "1.0");
        List<API> testAPIs = new ArrayList<>();
        testAPIs.add(testAPI1);
        testAPIs.add(testAPI2);

        APIFilter filter = new APIFilter.Builder().hasApiPath("/api/v1/resource").hasQueryStringVersion("1.0").hasVHost("host.customer.com").build();

        // Must fail (throw an Exception) as the API is really not unique, even if we filter with the QueryVersion and VHost
        API uniqueAPI = apiManagerAPIAdapter.getUniqueAPI(testAPIs, filter);
        Assert.assertEquals(uniqueAPI, testAPI2);
    }

    @Test(expectedExceptions = AppException.class, expectedExceptionsMessageRegExp = "No unique API found.*")
    public void testNoUniqueFoundMixedVHost() throws AppException {
        API testAPI1 = createTestAPI("/api/v1/resource", "host.customer.com", "1.0");
        API testAPI2 = createTestAPI("/api/v1/resource", "other.customer.com", "1.0");
        List<API> testAPIs = new ArrayList<>();
        testAPIs.add(testAPI1);
        testAPIs.add(testAPI2);

        APIFilter filter = new APIFilter.Builder().hasApiPath("/api/v1/resource").hasQueryStringVersion("1.0").build();

        // Must fail (throw an Exception) as the API is really not unique, if we filter with the QueryVersion only
        API uniqueAPI = apiManagerAPIAdapter.getUniqueAPI(testAPIs, filter);
        Assert.assertEquals(uniqueAPI, testAPI2);
    }

    @Test
    public void testUniqueApiWithoutVhostAndQueryStringRouting() throws AppException {
        API testAPI1 = createTestAPIWithStateAndVersion("/api/v1/resource", "deprecated", "1.0");
        API testAPI2 = createTestAPIWithStateAndVersion("/api/v1/resource", "deprecated", "2.0");
        API testAPI3 = createTestAPIWithStateAndVersion("/api/v1/resource", "published", "3.0");

        List<API> testAPIs = new ArrayList<>();
        testAPIs.add(testAPI1);
        testAPIs.add(testAPI2);
        testAPIs.add(testAPI3);

        APIFilter filter = new APIFilter.Builder().hasApiPath("/api/v1/resource").hasState("published").hasVersion("3.0").build();

        // Must fail (throw an Exception) as the API is really not unique, if we filter with the QueryVersion only
        API uniqueAPI = apiManagerAPIAdapter.getUniqueAPI(testAPIs, filter);
        Assert.assertEquals(uniqueAPI, testAPI3);
    }

    private static API createTestAPIWithStateAndVersion(String apiPath, String state, String version) {
        API testAPI = new API();
        testAPI.setPath(apiPath);
        testAPI.setState(state);
        testAPI.setVersion(version);
        return testAPI;
    }


    private static API createTestAPI(String apiPath, String vhost, String queryVersion) {
        API testAPI = new API();
        testAPI.setPath(apiPath);
        testAPI.setVhost(vhost);
        testAPI.setApiRoutingKey(queryVersion);
        testAPI.setState("unpublished");
        return testAPI;
    }

    @Test
    public void createAPIProxy() throws AppException {
        APIManagerAPIAdapter apiManagerAPIAdapter = apiManagerAdapter.getApiAdapter();
        Organization organization = orgAdapter.getOrgForName("orga");
        API api = new API();
        api.setName("petstore");
        api.setPath("/api/v3");
        api.setVersion("1.1");
        api.setDescriptionType("original");
        api.setSummary("Petstore api");
        api.setState("published");
        api.setOrganization(organization);
        API createdAPI = apiManagerAPIAdapter.createAPIProxy(api);
        Assert.assertNotNull(createdAPI);
    }

    @Test
    public void updateAPIProxy() throws AppException {
        Organization organization = orgAdapter.getOrgForName("orga");
        API api = new API();
        api.setName("petstore");
        api.setPath("/api/v3");
        api.setVersion("1.1");
        api.setDescriptionType("original");
        api.setSummary("Petstore api");
        api.setState("published");
        api.setOrganization(organization);
        api.setId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        API updateAPI = apiManagerAPIAdapter.updateAPIProxy(api);
        Assert.assertEquals(updateAPI.getState(), "published");
    }

    @Test
    public void deleteAPIProxy() throws AppException {
        Organization organization = orgAdapter.getOrgForName("orga");
        API api = new API();
        api.setName("petstore");
        api.setPath("/api/v3");
        api.setVersion("1.1");
        api.setDescriptionType("original");
        api.setSummary("Petstore api");
        api.setState("published");
        api.setOrganization(organization);
        api.setId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        try {
            apiManagerAPIAdapter.deleteAPIProxy(api);
        } catch (AppException e) {
            Assert.fail("Unable to delete API", e);
        }
    }

    @Test
    public void deleteBackendAPI() throws AppException {
        Organization organization = orgAdapter.getOrgForName("orga");
        API api = new API();
        api.setName("petstore");
        api.setPath("/api/v3");
        api.setVersion("1.1");
        api.setDescriptionType("original");
        api.setSummary("Petstore api");
        api.setState("published");
        api.setOrganization(organization);
        api.setId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        api.setApiId("1f4263ca-7f03-41d9-9d34-9eff79d29bd8");
        try {
            apiManagerAPIAdapter.deleteBackendAPI(api);
        } catch (AppException e) {
            Assert.fail("Unable to delete backend API", e);
        }
    }

    @Test
    public void publishAPIDoNothing() throws AppException {
        Organization organization = orgAdapter.getOrgForName("orga");
        API api = new API();
        api.setName("petstore");
        api.setPath("/api/v3");
        api.setVersion("1.1");
        api.setDescriptionType("original");
        api.setSummary("Petstore api");
        api.setState("published");
        api.setOrganization(organization);
        api.setId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        try {
            apiManagerAPIAdapter.publishAPI(api, "api.axway.com");
        } catch (AppException e) {
            Assert.fail("Unable to publish API", e);
        }
    }

    @Test
    public void publishAPI() throws AppException {
        Organization organization = orgAdapter.getOrgForName("orga");
        API api = new API();
        api.setName("petstore");
        api.setPath("/api/v3");
        api.setVersion("1.1");
        api.setDescriptionType("original");
        api.setSummary("Petstore api");
        api.setState("unpublished");
        api.setOrganization(organization);
        api.setId("e4ded8c8-0a40-4b50-bc13-552fb7209150");

        try {
            apiManagerAPIAdapter.publishAPI(api, "api.axway.com");
        } catch (AppException e) {
            Assert.fail("Unable to publish API", e);
        }
    }

    @Test
    public void getAPIDatFile() throws AppException {
        Organization organization = orgAdapter.getOrgForName("orga");
        API api = new API();
        api.setName("petstore");
        api.setPath("/api/v3");
        api.setVersion("1.1");
        api.setDescriptionType("original");
        api.setSummary("Petstore api");
        api.setState("published");
        api.setOrganization(organization);
        byte[] apiExportDat = apiManagerAPIAdapter.getAPIDatFile(api, Utils.getEncryptedPassword());
        Assert.assertNotNull(apiExportDat);
    }

    @Test
    public void updateAPIStatus() throws AppException {
        Organization organization = orgAdapter.getOrgForName("orga");
        API api = new API();
        api.setName("petstore");
        api.setPath("/api/v3");
        api.setVersion("1.1");
        api.setDescriptionType("original");
        api.setSummary("Petstore api");
        api.setState("unpublished");
        api.setOrganization(organization);
        api.setId("e4ded8c8-0a40-4b50-bc13-552fb7209150");

        try {
            apiManagerAPIAdapter.updateAPIStatus(api, "published", "api.axway.com");
        } catch (AppException e) {
            Assert.fail("Unable to update API status", e);
        }
    }

    @Test
    public void updateRetirementDateDoNothing() throws AppException {
        Organization organization = orgAdapter.getOrgForName("orga");
        API api = new API();
        api.setName("petstore");
        api.setPath("/api/v3");
        api.setVersion("1.1");
        api.setDescriptionType("original");
        api.setSummary("Petstore api");
        api.setState("unpublished");
        api.setOrganization(organization);
        api.setId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.DATE, 30);

        try {
            apiManagerAPIAdapter.updateRetirementDate(api, calendar.getTimeInMillis());
        } catch (AppException e) {
            Assert.fail("Unable to update Retirement status", e);
        }
    }

    @Test
    public void updateRetirementDate() throws AppException {
        Organization organization = orgAdapter.getOrgForName("orga");
        API api = new API();
        api.setName("petstore");
        api.setPath("/api/v3");
        api.setVersion("1.1");
        api.setDescriptionType("original");
        api.setSummary("Petstore api");
        api.setState("deprecated");
        api.setOrganization(organization);
        api.setId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.DATE, 30);

        try {
            apiManagerAPIAdapter.updateRetirementDate(api, calendar.getTimeInMillis());
        } catch (AppException e) {
            Assert.fail("Unable to update Retirement status", e);
        }
    }

    @Test
    public void importBackendAPI() throws AppException {
        Organization organization = orgAdapter.getOrgForName("orga");
        API api = new API();
        api.setName("petstore");
        api.setPath("/api/v3");
        api.setVersion("1.1");
        api.setDescriptionType("original");
        api.setSummary("Petstore api");
        api.setState("unpublished");
        api.setOrganization(organization);
        ClassLoader classLoader = this.getClass().getClassLoader();
        String specDirPath = classLoader.getResource("com/axway/apim/adapter/spec/").getFile();
        APISpecification apiSpecification = APISpecificationFactory.getAPISpecification("openapi.json", specDirPath, "petstore");
        api.setApiDefinition(apiSpecification);
        API importedAPI = apiManagerAPIAdapter.importBackendAPI(api, null);
        Assert.assertNotNull(importedAPI);
    }

    @Test
    public void importBackendAPIWsdl() throws AppException {
        Organization organization = orgAdapter.getOrgForName("orga");
        API api = new API();
        api.setName("petstore");
        api.setPath("/api/v3");
        api.setVersion("1.1");
        api.setDescriptionType("original");
        api.setSummary("Petstore api");
        api.setState("unpublished");
        api.setOrganization(organization);
        ClassLoader classLoader = this.getClass().getClassLoader();
        String specDirPath = classLoader.getResource("com/axway/apim/adapter/spec/").getFile();
        APISpecification apiSpecification = APISpecificationFactory.getAPISpecification("sample.wsdl", specDirPath, "wsdl");
        api.setApiDefinition(apiSpecification);
        API importedAPI = apiManagerAPIAdapter.importBackendAPI(api, null);
        Assert.assertNotNull(importedAPI);
    }

    @Test
    public void getAPIWithId() throws AppException {
        API api = apiManagerAPIAdapter.getAPIWithId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        Assert.assertNotNull(api);
    }

    @Test
    public void updateAPIImage() throws AppException {
        API api = apiManagerAPIAdapter.getAPIWithId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        String filePath = this.getClass().getClassLoader().getResource("com/axway/apim/images/API-Logo.jpg").getFile();
        Image image = Image.createImageFromFile(new File(filePath));
        apiManagerAPIAdapter.updateAPIImage(api, image);
    }

    @Test
    public void addClientApplications() throws AppException {
        API api = apiManagerAPIAdapter.getAPIWithId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        apiManagerAPIAdapter.addClientApplications(api, new APIFilter.Builder().includeClientApplications(true).build());
    }

    @Test
    public void grantClientOrganizationAll() throws AppException {
        Organization organization = orgAdapter.getOrgForName("orga");
        List<Organization> organizations = new ArrayList<>();
        organizations.add(organization);
        API api = apiManagerAPIAdapter.getAPIWithId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        apiManagerAPIAdapter.grantClientOrganization(organizations, api, true);
    }

    @Test
    public void grantClientApplication() throws AppException {
        ClientAppFilter clientAppFilter = new ClientAppFilter.Builder()
            .hasName("Test App 2008")
            .build();
        ClientApplication clientApplication = apiManagerAdapter.getAppAdapter().getApplication(clientAppFilter);
        API api = apiManagerAPIAdapter.getAPIWithId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        apiManagerAPIAdapter.grantClientApplication(clientApplication, api);

    }

    @Test
    public void revokeClientOrganization() throws AppException {
        Organization organization = orgAdapter.getOrgForName("orga");
        List<Organization> organizations = new ArrayList<>();
        organizations.add(organization);
        API api = apiManagerAPIAdapter.getAPIWithId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        apiManagerAPIAdapter.revokeClientOrganization(organizations, api);
    }

    @Test
    public void revokeClientApplication() throws AppException {
        ClientAppFilter clientAppFilter = new ClientAppFilter.Builder()
            .hasName("Test App 2008")
            .build();
        ClientApplication clientApplication = apiManagerAdapter.getAppAdapter().getApplication(clientAppFilter);
        API api = apiManagerAPIAdapter.getAPIWithId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        apiManagerAPIAdapter.revokeClientApplication(clientApplication, api);
    }

    @Test
    public void grantClientOrganization() throws AppException {
        Organization organization = orgAdapter.getOrgForName("orga");
        List<Organization> organizations = new ArrayList<>();
        organizations.add(organization);
        API api = apiManagerAPIAdapter.getAPIWithId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        apiManagerAPIAdapter.grantClientOrganization(organizations, api, false);
    }

    @Test
    public void upgradeAccessToNewerAPIWrapper() throws AppException {
        APIFilter filter = new APIFilter.Builder()
            .hasId("e4ded8c8-0a40-4b50-bc13-552fb7209150")
            .build();
        API api = apiManagerAPIAdapter.getAPI(filter, true);
        api.setApplications(new ArrayList<>());
        apiManagerAPIAdapter.upgradeAccessToNewerAPIWrapper(api, api, false, false, 0);
    }

    @Test
    public void loadActualAPI() throws IOException {
        APIFilter filter = new APIFilter.Builder()
            .hasId("e4ded8c8-0a40-4b50-bc13-552fb7209150")
            .build();
        API api = apiManagerAPIAdapter.getAPI(filter, true);
        Assert.assertNotNull(api.getOrganization(), "API should have an organization");
    }

    @Test
    public void testTranslateMethodToName() throws IOException {
        APIFilter filter = new APIFilter.Builder()
            .translateMethods(APIFilter.METHOD_TRANSLATION.AS_NAME)
            .hasId("e4ded8c8-0a40-4b50-bc13-552fb7209150")
            .build();
        API api = apiManagerAPIAdapter.getAPI(filter, true);

        Assert.assertEquals(api.getOutboundProfiles().size(), 2);
        Map<String, OutboundProfile> outboundProfiles = api.getOutboundProfiles();
        Assert.assertNotNull(outboundProfiles.get("_default"), "Expected to find default outbound profile");
        Assert.assertNotNull(outboundProfiles.get("deletePet").getApiMethodId(), "deletePet");
        Assert.assertEquals(outboundProfiles.get("deletePet").getApiId(), "1f4263ca-7f03-41d9-9d34-9eff79d29bd8");
        Assert.assertEquals(outboundProfiles.get("deletePet").getApiMethodId(), "7a0c6ce1-187b-47bc-b4dc-cfa1f12aa042");
        Assert.assertEquals(outboundProfiles.get("deletePet").getApiMethodName(), "deletePet");

        Assert.assertEquals(api.getInboundProfiles().size(), 2);
        Map<String, InboundProfile> inboundProfiles = api.getInboundProfiles();
        Assert.assertNotNull(inboundProfiles.get("_default"), "Expected to find default outbound profile");
        Assert.assertNotNull(inboundProfiles.get("createUser"), "Expected to find Inbound profile named createdUser");
    }

    @Test
    public void testTranslateMethodToId() throws IOException {
        APIFilter filter = new APIFilter.Builder()
            .hasId("e4ded8c8-0a40-4b50-bc13-552fb7209150")
            .build();
        API api = apiManagerAPIAdapter.getAPI(filter, true);

        Assert.assertEquals(api.getOutboundProfiles().size(), 2);
        Map<String, OutboundProfile> outboundProfiles = api.getOutboundProfiles();
        Assert.assertNotNull(outboundProfiles.get("_default"), "Expected to find default outbound profile");
        Assert.assertNotNull(outboundProfiles.get("bf742930-5fdd-4e49-b9ae-b8fdecd37ffa"), "Expected to get deletePet based on the method per ID");

        Assert.assertEquals(api.getInboundProfiles().size(), 2);
        Map<String, InboundProfile> inboundProfiles = api.getInboundProfiles();
        Assert.assertNotNull(inboundProfiles.get("_default"), "Expected to find default outbound profile");
        Assert.assertNotNull(inboundProfiles.get("a544b66c-6f2b-4c00-999c-6816d482bcde"), "Expected to get createUser based on the method per ID");
    }

    @Test
    public void testTranslatePolicyToExternalName() throws IOException {
        // Get the API to test with
        APIFilter filter = new APIFilter.Builder()
            .translatePolicies(APIFilter.POLICY_TRANSLATION.TO_NAME)
            .hasId("e4ded8c8-0a40-4b50-bc13-552fb7209150")
            .build();

        API api = apiManagerAPIAdapter.getAPI(filter, true);

        Assert.assertEquals(api.getOutboundProfiles().get("_default").getRequestPolicy().getName(), "Validate Size & Token");
        Assert.assertEquals(api.getOutboundProfiles().get("_default").getRoutePolicy().getName(), "Http Proxy Router");
        Assert.assertEquals(api.getOutboundProfiles().get("_default").getResponsePolicy().getName(), "Remove Header & Audit data");
        Assert.assertEquals(api.getOutboundProfiles().get("_default").getFaultHandlerPolicy().getName(), "Default Fault Handler");
    }

    @Test
    public void loadAPIIncludingQuota() throws IOException {
        APIFilter filter = new APIFilter.Builder()
            .includeQuotas(true)
            .includeClientApplications(true)
            .hasId("e4ded8c8-0a40-4b50-bc13-552fb7209150")
            .build();

        API api = apiManagerAPIAdapter.getAPI(filter, true);

        Assert.assertNotNull(api.getSystemQuota(), "Should have a system quota");
        Assert.assertEquals(api.getSystemQuota().getRestrictions().size(), 1, "Expected one system quota restrictions");
        Assert.assertEquals(api.getSystemQuota().getRestrictions().get(0).getType(), QuotaRestrictionType.throttle);
        Assert.assertEquals(api.getSystemQuota().getRestrictions().get(0).getConfig().get("messages"), "1000");
        Assert.assertEquals(api.getSystemQuota().getRestrictions().get(0).getConfig().get("period"), "second");
        Assert.assertEquals(api.getSystemQuota().getRestrictions().get(0).getConfig().get("per"), "2");

        Assert.assertNotNull(api.getApplicationQuota(), "Should have an application default quota");
        Assert.assertEquals(api.getApplicationQuota().getRestrictions().size(), 1, "Expected one system quota restrictions");
    }

    @Test
    public void loadAPIIncludingClientOrgs() throws IOException {
        APIFilter filter = new APIFilter.Builder()
            .includeClientOrganizations(true)
            .hasId("e4ded8c8-0a40-4b50-bc13-552fb7209150")
            .build();

        API api = apiManagerAPIAdapter.getAPI(filter, true);

        Assert.assertNotNull(api.getClientOrganizations(), "Should have a some client organizations");
        Assert.assertEquals(api.getClientOrganizations().size(), 4, "Expected client organization");
    }

    @Test
    public void loadAPIIncludingClientApps() throws IOException {
        APIFilter filter = new APIFilter.Builder()
            .includeClientApplications(true)
            .includeQuotas(true)
            .hasId("e4ded8c8-0a40-4b50-bc13-552fb7209150")
            .build();
        API api = apiManagerAPIAdapter.getAPI(filter, true);

        Assert.assertNotNull(api.getApplications(), "Should have a some client applications");
        Assert.assertEquals(api.getApplications().size(), 1, "Should have a some client applications");
        Assert.assertEquals(api.getApplications().get(0).getId(), "5feb31fe-fb8b-4c21-8132-39f01e2c6440", "We should have a an API-Access for the test api");

        Assert.assertNotNull(api.getApplications(), "should have a subscribed application");
        Assert.assertNotNull(api.getApplications().get(0).getAppQuota(), "Subscribed application should have a quota");
    }

    @Test
    public void pollCatalog() throws AppException {
        boolean status = apiManagerAPIAdapter.pollCatalogForPublishedState("e4ded8c8-0a40-4b50-bc13-552fb7209150", "Test-App-API2-4618", "published");
        Assert.assertTrue(status);
    }

    @Test
    public void pollCatalogUnpublished() throws AppException {
        boolean status = apiManagerAPIAdapter.pollCatalogForPublishedState("e4ded8c8-0a40-4b50-bc13-552fb7209150", "Test-App-API2-4618", "unpublished");
        Assert.assertTrue(status);
    }

    @Test(expectedExceptions = AppException.class)
    public void pollCatalogException() throws AppException {
        boolean status = apiManagerAPIAdapter.pollCatalogForPublishedState("d90122a7-9f47-420c-85ca-926125ea7bf6-invalid", "Test-App-API2-4618", "published");
        Assert.assertFalse(status);
    }

    @Test
    public void isBackendApiExists() {
        API api = new API();
        api.setApiId("1f4263ca-7f03-41d9-9d34-9eff79d29bd8");
        Assert.assertTrue(apiManagerAPIAdapter.isBackendApiExists(api));
    }

    @Test
    public void isBackendApiNotExists() {
        API api = new API();
        api.setApiId("1f4263ca-7f03-41d9-9d34-9eff79d29bd8-not");
        Assert.assertFalse(apiManagerAPIAdapter.isBackendApiExists(api));
    }

    @Test
    public void isFrontendApiExists() {
        API api = new API();
        api.setId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        Assert.assertTrue(apiManagerAPIAdapter.isFrontendApiExists(api));
    }

    @Test
    public void isFrontendApiNotExists() {
        API api = new API();
        api.setId("e4ded8c8-0a40-4b50-bc13-552fb7209150-not");
        Assert.assertFalse(apiManagerAPIAdapter.isFrontendApiExists(api));
    }


    @Test
    public void importFromWSDL() throws IOException {
        API api = new API();
        api.setName("wsdl");
        api.setApiDefinition(new APISpecification() {

            public String getApiSpecificationFile() {
                return "https://localhost/services/test.wsdl";
            }

            @Override
            public byte[] getApiSpecificationContent() {
                return "test".getBytes();
            }

            @Override
            public void updateBasePath(String basePath, String host) {

            }

            @Override
            public void configureBasePath(String backendBasePath, API api) throws AppException {

            }

            @Override
            public String getDescription() {
                return null;
            }

            @Override
            public APISpecType getAPIDefinitionType() throws AppException {
                return null;
            }

            @Override
            public boolean parse(byte[] apiSpecificationContent) throws AppException {
                return false;
            }
        });
        Organization organization = new Organization();
        organization.setId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        api.setOrganization(organization);
        JsonNode jsonNode = apiManagerAPIAdapter.importFromWSDL(api);
        Assert.assertEquals("Test-App-API1-2285", jsonNode.get("name").asText());
    }

    @Test
    public void importFromSwagger() throws AppException {
        API api = new API();
        api.setName("Test-App-API1-2285");
        api.setApiDefinition(new APISpecification() {
            @Override
            public byte[] getApiSpecificationContent() {
                return "test".getBytes();
            }

            @Override
            public void updateBasePath(String basePath, String host) {

            }

            @Override
            public void configureBasePath(String backendBasePath, API api) throws AppException {

            }

            @Override
            public String getDescription() {
                return null;
            }

            @Override
            public APISpecType getAPIDefinitionType() throws AppException {
                return null;
            }

            @Override
            public boolean parse(byte[] apiSpecificationContent) throws AppException {
                return false;
            }
        });
        Organization organization = new Organization();
        organization.setId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        api.setOrganization(organization);
        JsonNode jsonNode = apiManagerAPIAdapter.importFromSwagger(api);
        Assert.assertEquals("Test-App-API1-2285", jsonNode.get("name").asText());
    }


    @Test
    public void importGraphql() throws AppException {
        API api = new API();
        api.setName("graph");
        api.setApiDefinition(new APISpecification() {
            @Override
            public byte[] getApiSpecificationContent() {
                return "test".getBytes();
            }

            @Override
            public void updateBasePath(String basePath, String host) {

            }

            @Override
            public void configureBasePath(String backendBasePath, API api) throws AppException {

            }

            @Override
            public String getDescription() {
                return null;
            }

            @Override
            public APISpecType getAPIDefinitionType() throws AppException {
                return null;
            }

            @Override
            public boolean parse(byte[] apiSpecificationContent) throws AppException {
                return false;
            }
        });
        Organization organization = new Organization();
        organization.setId("e4ded8c8-0a40-4b50-bc13-552fb7209150");
        api.setOrganization(organization);
        JsonNode jsonNode = apiManagerAPIAdapter.importGraphql(api, "https://localhost/graphql");
        Assert.assertEquals("graph", jsonNode.get("name").asText());
    }


    @Test
    public void updateAPIProxyWithBasicAuthEmptyPassword() throws IOException {
        String testConfig = this.getClass().getResource("/com/axway/apim/adapter/conf/outbound_basic_auth_empty_password.json").getPath();
        File file = new File(testConfig);
        ObjectMapper mapper = Utils.createObjectMapper(new File(testConfig));
        SimpleModule module = new SimpleModule();
        module.addDeserializer(QuotaRestriction.class, new QuotaRestrictionDeserializer(QuotaRestrictionDeserializer.DeserializeMode.configFile, false));
        // We would like to get back the original AppExcepption instead of a JsonMappingException
        mapper.disable(DeserializationFeature.WRAP_EXCEPTIONS);
        mapper.registerModule(module);
        ObjectReader reader = mapper.reader();
        API baseConfig = reader.forType(API.class).readValue(file);
        System.out.println(baseConfig.getAuthenticationProfiles());

        ObjectMapper objectMapper = new ObjectMapper();
        String[] serializeAllExcept = apiManagerAPIAdapter.getSerializeAllExcept();
        objectMapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        FilterProvider filter = new SimpleFilterProvider().setDefaultFilter(
            SimpleBeanPropertyFilter.serializeAllExcept(serializeAllExcept));
        objectMapper.setFilterProvider(filter);

        System.out.println(objectMapper.writeValueAsString(baseConfig));
    }

    @Test
    public void filterApiBasedOnStatePublished() throws AppException {
        API api = new API();
        api.setState("published");
        api.setPath("/v1/api");
        api.setVersion("1.0.2");
        api.setApiId("1f4263ca-7f03-41d9-9d34-9eff79d29bd8");

        API deprecated = new API();
        deprecated.setState("deprecated");
        deprecated.setPath("/v1/api");
        deprecated.setVersion("1.0.1");

        deprecated.setApiId("1f4263ca-7f03-41d9-9d34-9eff79d29bd8");

        List<API> apis = new ArrayList<>();
        apis.add(api);
        apis.add(deprecated);
        APIFilter apiFilter = new APIFilter.Builder().hasApiPath("/v1/api").build();
        API result = apiManagerAPIAdapter.filterApiBasedOnState(apis, apiFilter );
        Assert.assertEquals(result.getVersion(), "1.0.2");
    }

    @Test(expectedExceptions = AppException.class, expectedExceptionsMessageRegExp = "No unique API found.*")
    public void filterApiBasedOnStateUnPublished() throws AppException {
        API api = new API();
        api.setState("unpublished");
        api.setPath("/v1/api");
        api.setVersion("1.0.2");
        api.setApiId("1f4263ca-7f03-41d9-9d34-9eff79d29bd8");

        API deprecated = new API();
        deprecated.setState("deprecated");
        deprecated.setPath("/v1/api");
        deprecated.setVersion("1.0.1");

        deprecated.setApiId("1f4263ca-7f03-41d9-9d34-9eff79d29bd8");

        List<API> apis = new ArrayList<>();
        apis.add(api);
        apis.add(deprecated);
        APIFilter apiFilter = new APIFilter.Builder().hasApiPath("/v1/api").build();
        API result = apiManagerAPIAdapter.filterApiBasedOnState(apis, apiFilter );
        Assert.assertEquals(result.getVersion(), "1.0.2");
    }


    @Test(expectedExceptions = AppException.class, expectedExceptionsMessageRegExp = "No unique API found.*")
    public void filterApiBasedOnStateDeprecate() throws AppException {
        API api = new API();
        api.setState("delete");
        api.setPath("/v1/api");
        api.setVersion("1.0.2");
        api.setApiId("1f4263ca-7f03-41d9-9d34-9eff79d29bd8");

        API deprecated = new API();
        deprecated.setState("deprecated");
        deprecated.setPath("/v1/api");
        deprecated.setVersion("1.0.1");

        deprecated.setApiId("1f4263ca-7f03-41d9-9d34-9eff79d29bd8");

        List<API> apis = new ArrayList<>();
        apis.add(api);
        apis.add(deprecated);
        APIFilter apiFilter = new APIFilter.Builder().hasApiPath("/v1/api").build();
        API result = apiManagerAPIAdapter.filterApiBasedOnState(apis, apiFilter );
        Assert.assertEquals(result.getVersion(), "1.0.1");
    }

    @Test(expectedExceptions = AppException.class, expectedExceptionsMessageRegExp = "No unique API found.*")
    public void filterApiBasedOnStateNoMatch() throws AppException {
        API api = new API();
        api.setState("delete");
        api.setPath("/v1/api");
        api.setVersion("1.0.2");
        api.setApiId("1f4263ca-7f03-41d9-9d34-9eff79d29bd8");
        List<API> apis = new ArrayList<>();
        apis.add(api);
        APIFilter apiFilter = new APIFilter.Builder().hasApiPath("/v1/api").build();
        apiManagerAPIAdapter.filterApiBasedOnState(apis, apiFilter );

    }

    @Test
    public void importAPIDatFileTest() throws AppException {
        Organization organization = orgAdapter.getOrgForName("orga");
        String filePath = this.getClass().getClassLoader().getResource("com/axway/apim/adapter/api-export.dat").getFile();
        apiManagerAPIAdapter.importAPIDatFile(new File(filePath),"changeme", organization.getId());
    }

    /**
     * Issue #581: The same API is updated more than once (e.g. proxy update and backendBasePath update). The profiles
     * given by method name are translated in place, which must not fail the second time.
     */
    @Test
    public void translateMethodIdsMoreThanOnce() throws AppException {
        String apiId = "e4ded8c8-0a40-4b50-bc13-552fb7209150";
        APIMethod deletePet = apiManagerAdapter.getMethodAdapter().getMethodForName(apiId, "deletePet");
        API api = new API();
        api.setId(apiId);
        Map<String, InboundProfile> inboundProfiles = new HashMap<>();
        inboundProfiles.put("_default", new InboundProfile());
        inboundProfiles.put("deletePet", new InboundProfile());
        api.setInboundProfiles(inboundProfiles);

        apiManagerAPIAdapter.translateMethodIds(api, apiId, APIFilter.METHOD_TRANSLATION.AS_ID);
        apiManagerAPIAdapter.translateMethodIds(api, apiId, APIFilter.METHOD_TRANSLATION.AS_ID);
        Assert.assertEquals(api.getInboundProfiles().size(), 2);
        Assert.assertTrue(api.getInboundProfiles().containsKey(deletePet.getId()), "Profile must be translated to the ID of the method");
        Assert.assertFalse(api.getInboundProfiles().containsKey("deletePet"));

        apiManagerAPIAdapter.translateMethodIds(api, apiId, APIFilter.METHOD_TRANSLATION.AS_NAME);
        apiManagerAPIAdapter.translateMethodIds(api, apiId, APIFilter.METHOD_TRANSLATION.AS_NAME);
        Assert.assertEquals(api.getInboundProfiles().size(), 2, "No profile must get lost");
        Assert.assertTrue(api.getInboundProfiles().containsKey("deletePet"), "Profile must be translated to the name of the method");
        Assert.assertFalse(api.getInboundProfiles().containsKey(deletePet.getId()));
    }

    private static final String APP_QUOTA_PATH = "/api/portal/v1.4/applications/%s/quota";

    private ClientApplication appWithQuota(String appId, String quotaId, String apiId) {
        ClientApplication app = new ClientApplication();
        app.setId(appId);
        app.setName("App " + appId);
        APIQuota quota = new APIQuota();
        quota.setId(quotaId);
        List<QuotaRestriction> restrictions = new ArrayList<>();
        if (apiId != null) {
            QuotaRestriction restriction = new QuotaRestriction();
            restriction.setApiId(apiId);
            restriction.setMethod("*");
            restriction.setType(QuotaRestrictionType.throttle);
            Map<String, String> config = new HashMap<>();
            config.put("messages", "10");
            config.put("period", "second");
            restriction.setConfig(config);
            restrictions.add(restriction);
        }
        quota.setRestrictions(restrictions);
        app.setAppQuota(quota);
        return app;
    }

    private API apiWithApplications(ClientApplication... apps) throws AppException {
        APIFilter filter = new APIFilter.Builder().hasId("e4ded8c8-0a40-4b50-bc13-552fb7209150").build();
        API api = apiManagerAPIAdapter.getAPI(filter, true);
        api.setApplications(new ArrayList<>(Arrays.asList(apps)));
        return api;
    }

    // Issue #593: An app with an overridden quota without restrictions must not be updated, just because another app was
    @Test
    public void upgradeAccessDoesNotUpdateEmptyAppQuotaOfOtherApp() throws AppException {
        String appWithRestriction = "11111111-1111-1111-1111-111111111111";
        String appWithoutRestriction = "22222222-2222-2222-2222-222222222222";
        WireMock.configureFor("localhost", 8075);
        getWireMockServer().stubFor(WireMock.put(WireMock.urlPathMatching(String.format(APP_QUOTA_PATH, ".*"))).willReturn(WireMock.ok()));
        getWireMockServer().resetRequests();
        API api = apiWithApplications();
        api.setApplications(new ArrayList<>(Arrays.asList(
            appWithQuota(appWithRestriction, "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa", api.getId()),
            appWithQuota(appWithoutRestriction, "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb", null))));
        apiManagerAPIAdapter.upgradeAccessToNewerAPIWrapper(api, api, false, false, 0);
        getWireMockServer().verify(1, WireMock.putRequestedFor(WireMock.urlPathEqualTo(String.format(APP_QUOTA_PATH, appWithRestriction))));
        getWireMockServer().verify(0, WireMock.putRequestedFor(WireMock.urlPathEqualTo(String.format(APP_QUOTA_PATH, appWithoutRestriction))));
    }

    @Test
    public void upgradeAccessIgnoresAppWithOnlyEmptyAppQuota() throws AppException {
        String appWithoutRestriction = "22222222-2222-2222-2222-222222222222";
        getWireMockServer().resetRequests();
        API api = apiWithApplications();
        api.setApplications(new ArrayList<>(Collections.singletonList(
            appWithQuota(appWithoutRestriction, "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb", null))));
        apiManagerAPIAdapter.upgradeAccessToNewerAPIWrapper(api, api, false, false, 0);
        getWireMockServer().verify(0, WireMock.putRequestedFor(WireMock.urlPathMatching(String.format(APP_QUOTA_PATH, ".*"))));
    }

    @Test
    public void upgradeAccessIgnoresRestrictionOfOtherAPI() throws AppException {
        String appId = "33333333-3333-3333-3333-333333333333";
        getWireMockServer().resetRequests();
        API api = apiWithApplications();
        api.setApplications(new ArrayList<>(Collections.singletonList(
            appWithQuota(appId, "cccccccc-cccc-cccc-cccc-cccccccccccc", "99999999-9999-9999-9999-999999999999"))));
        apiManagerAPIAdapter.upgradeAccessToNewerAPIWrapper(api, api, false, false, 0);
        getWireMockServer().verify(0, WireMock.putRequestedFor(WireMock.urlPathEqualTo(String.format(APP_QUOTA_PATH, appId))));
    }
}
