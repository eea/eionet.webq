<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="sec" uri="http://www.springframework.org/security/tags" %>

<c:set var="contextPath" value="${pageContext.request.contextPath}"/>

<h1>Add new user</h1>
<div id="operations">
    <ul>
        <li><a href="${contextPath}/users/view" >back to users</a></li>
    </ul>
</div>
<form action="add" method="post" modelAttribute="user">
    <sec:csrfInput/>
    <table class="datatable">
        <tr>
            <th scope="row"><label for="userName">Username</label></th>
            <td><input id="userName" name="userName" type="text"></td>
        </tr>
        <tr>
            <th scope="row"><label for="roles">Select user role</label></th>
            <td>
                <c:forEach var="validRole" items="${allRoles}">
                    <input type="radio" name="role" value="<c:out value="${validRole}" />" ><c:out value="${validRole}" /><br/>
                </c:forEach>
            </td>
        </tr>
    </table>
    <input type="submit" value="Add user">
</form>