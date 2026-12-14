*** Test Cases ***
Import while_boolean
    ${i}=    Set Variable    ${0}
    WHILE    $i < 1
        Import Resource    action.resource
        ${i}=    Set Variable    ${1}
    END
    ${result}=    Resource Marker
    Should Be Equal    ${result}    OK
