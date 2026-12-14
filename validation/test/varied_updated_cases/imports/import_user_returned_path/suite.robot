*** Test Cases ***
Import User Returned Path
    ${file}    Resource Filename
    Import Resource    ${CURDIR}/assets/${file}
    ${value}    Resource Marker
    Should Be Equal    ${value}    imported
*** Keywords ***
Resource Filename
    RETURN    marker.resource
