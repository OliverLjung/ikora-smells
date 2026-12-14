*** Test Cases ***
Import subtract
    ${i}    Set Variable    ${0}
    WHILE    $i < 1
        IF    $i - 1 == -1
            Import Resource    ${CURDIR}/target.resource
        END
        ${i}    Evaluate    $i + 1
    END
    ${result}    Resource Marker
    Should Be Equal    ${result}    reached
