*** Test Cases ***
Import In While
    VAR    ${i}    ${0}
    WHILE    ${i} < 1
        Import Resource    ${CURDIR}/assets/marker.resource
        ${i}    Evaluate    ${i} + 1
    END
    ${value}    Resource Marker
    Should Be Equal    ${value}    imported
