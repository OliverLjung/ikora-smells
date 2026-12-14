*** Settings ***
Library          Collections

*** Test Cases ***
L01 Name From Dict In Outer Loop Used In Inner Loop With Empty Item
    ${names}    Create Dictionary    a=Step Red
    FOR    ${key}    IN    a
        ${name}    Get From Dictionary    ${names}    ${key}
        FOR    ${value}    IN    x    N    ${EMPTY}
            Run Keyword    ${name}    ${value}
        END
    END

L01a Literal Name In Outer Loop Used In Inner Loop With Empty Item
    FOR    ${key}    IN    a
        ${name}    Set Variable    Step Red
        FOR    ${value}    IN    x    ${EMPTY}
            Run Keyword    ${name}    ${value}
        END
    END

L01b Literal Name Used In Single Loop With Empty Item
    ${name}    Set Variable    Step Red
    FOR    ${value}    IN    x    ${EMPTY}
        Run Keyword    ${name}    ${value}
    END

L01c Literal Name In Outer Loop Used In Inner Loop Without Empty Item
    FOR    ${key}    IN    a
        ${name}    Set Variable    Step Red
        FOR    ${value}    IN    x    y
            Run Keyword    ${name}    ${value}
        END
    END

*** Keywords ***
Step Red
    [Arguments]    @{args}
    No Operation
