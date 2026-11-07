package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import com.jm.simpleorgchart.auth.LocalUserAuthorization;
import com.jm.simpleorgchart.user.UserRole;
import tools.jackson.databind.json.JsonMapper;

class OrganisationImportConfirmationBoundaryTests {
	static final String ID="00000000-0000-0000-0000-000000000001";
	static final String PATH="/api/organisation-import-previews/"+ID+"/confirmation";
	OrganisationImportConfirmationBoundaryFilter filter;
	@BeforeEach void setup() {
		var auth=mock(Authentication.class); var authorization=mock(LocalUserAuthorization.class);
		SecurityContextHolder.getContext().setAuthentication(auth); when(authorization.hasRole(auth,UserRole.ADMIN)).thenReturn(true);
		filter=new OrganisationImportConfirmationBoundaryFilter(authorization,JsonMapper.builder().build());
	}
	@AfterEach void clear() { SecurityContextHolder.clearContext(); }
	MockHttpServletRequest request() {
		var req=new MockHttpServletRequest("POST",PATH); req.addHeader("If-Match","\"one\""); req.addHeader("Idempotency-Key",ID); return req;
	}
	void rejected(MockHttpServletRequest request,int status) throws Exception {
		var invoked=new AtomicBoolean(); var response=new MockHttpServletResponse();
		filter.doFilter(request,response,(a,b)->invoked.set(true));
		assertThat(invoked).isFalse(); assertThat(response.getStatus()).isEqualTo(status);
		assertThat(response.getContentAsString()).doesNotContain("private@example.com",ID);
	}
	@ParameterizedTest @ValueSource(strings={" ","{}","private@example.com","a=b"})
	void rejectsEveryNonemptyBodyBeforeController(String content) throws Exception { var req=request();req.setContent(content.getBytes(StandardCharsets.UTF_8)); rejected(req,400); }
	@Test void rejectsUnknownLengthBody() throws Exception {
		var req=new MockHttpServletRequest("POST",PATH) { @Override public long getContentLengthLong(){return -1;} };
		req.setContent("private@example.com".getBytes(StandardCharsets.UTF_8)); rejected(req,400);
	}
	@Test void rejectsMultipartParts() throws Exception {
		var req=request(); req.setContentType("multipart/form-data;boundary=x"); req.addPart(new MockPart("file",new byte[]{1})); rejected(req,400);
	}
	@ParameterizedTest @ValueSource(strings={"If-Match","Idempotency-Key"})
	void rejectsRepeatedHeadersEvenWhenIdentical(String header) throws Exception { var req=request(); req.addHeader(header,req.getHeader(header)); rejected(req,400); }
	@ParameterizedTest @ValueSource(strings={"W/\"one\"","*","\"one\",\"two\""," \"one\"","private@example.com"})
	void rejectsNonExactStrongValidator(String value) throws Exception {var req=request();req.removeHeader("If-Match");req.addHeader("If-Match",value);rejected(req,400);}
	@Test void missingPreconditionIs428() throws Exception {var req=request();req.removeHeader("If-Match");rejected(req,428);}
	@Test void missingKeyAndNoncanonicalPreviewAreRejected() throws Exception {
		var req=request();req.removeHeader("Idempotency-Key");rejected(req,400);
		req=request();req.setRequestURI(PATH.replace(ID,"private@example.com"));rejected(req,400);
	}
	@ParameterizedTest @ValueSource(strings={"/api/user-import-previews/00000000-0000-0000-0000-000000000001/confirmation", "/api/organisation-import-previews/00000000-0000-0000-0000-000000000001/revalidations", "/api/organisation-import-drafts/00000000-0000-0000-0000-000000000001/previews"})
	void leavesOtherWorkflowAndTransitionRoutesUntouched(String path) throws Exception {
		var req=request();req.setRequestURI(path);req.setContent(new byte[]{1});var invoked=new AtomicBoolean();
		filter.doFilter(req,new MockHttpServletResponse(),(a,b)->invoked.set(true));assertThat(invoked).isTrue();
	}
	@Test void acceptsCanonicalEmptyRequest() throws Exception {var invoked=new AtomicBoolean();filter.doFilter(request(),new MockHttpServletResponse(),(a,b)->invoked.set(true));assertThat(invoked).isTrue();}
}
