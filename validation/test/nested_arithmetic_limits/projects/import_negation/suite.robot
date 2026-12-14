*** Test Cases ***
Import negation
    ${i}    Set Variable    ${0}
    WHILE    $i < 1
        IF    not $i
            Import Resource    ${CURDIR}/target.resource
        END
        ${i}    Evaluate    $i + 1
    END
    ${result}    Resource Marker
    Should Be Equal    ${result}    reached
