*** Test Cases ***
Import if_expression
    IF    len([1]) == 1
        Import Resource    action.resource
    END
    ${result}=    Resource Marker
    Should Be Equal    ${result}    OK
