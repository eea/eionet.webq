<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="sec" uri="http://www.springframework.org/security/tags" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions"%>

<script type="text/javascript" src="<c:url value="/js/jquery-1.10.2.min.js"/>"></script>
<script type="text/javascript" src="<c:url value="/js/jquery-ui-1.10.3.custom.min.js"/>"></script>
<link rel="stylesheet" type="text/css" href="<c:url value="/css/jquery-ui-1.10.3.custom.min.css"/>">

<c:set var="contextPath" value="${pageContext.request.contextPath}"/>

<h1>Users - Roles</h1>
<input id="add-role" type="button" href="${contextPath}/users/new" value="Add new User">
<table class="datatable">
    <tr>
        <th>User</th>
        <th>Roles</th>
        <th>Edit User</th>
        <th>Delete User</th>
    </tr>
    <c:forEach var="user" items="${allUsers}">
            <tr>
                <td>${fn:escapeXml(user.username)}</td>
                <td>
                    <c:forEach var="authority" items="${user.authorities}" varStatus="loopStatus">
                        ${fn:escapeXml(authority)}
                        <c:if test="${!loopStatus.last}"> , </c:if>
                    </c:forEach>
                </td>
                <td>
                    <input class="edit-button" type="button" value="Edit" href="${contextPath}/users/existing?userName=${fn:escapeXml(user.username)}">
                </td>
                <td>
                    <form class="delete-form" method="post" action="${contextPath}/users/delete">
                        <sec:csrfInput/>
                        <input type="hidden" name="userName" value="${fn:escapeXml(user.username)}">
                        <input class="delete-button" type="submit" value="Delete">
                    </form>
                </td>
            </tr>
    </c:forEach>
</table>
<script type="text/javascript">
    (function(){
        $('#add-role, .edit-button').click(function(){
            window.location.assign($(this).attr("href"));
        });
        $('.delete-form').submit(function(){
            return confirm("Are you sure you want to delete the user ?");
        });
    })();
</script>