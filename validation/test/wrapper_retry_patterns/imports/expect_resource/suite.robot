*** Test Cases ***
expect_resource
    ${name}    Run Keyword And Expect Error    *    Fail    marker.resource
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
