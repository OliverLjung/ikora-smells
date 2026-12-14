*** Settings ***
Library          Collections
Library          stub_lib.py
Resource         helper.resource

*** Test Cases ***
R03 Loop After Runtime Branch That Calls A Path Reader
    ${names}    Create List    Red
    ${table}    Create Dictionary    first=${names}
    ${flag}    Stub Flag
    IF    ${flag}
        Read Path    ${table}    first
    END
    FOR    ${color}    IN    @{names}
        Run Keyword    Step ${color}
    END

R03a Name Parts Known At Start Used After A Runtime Branch That Calls A Path Reader
    ${base}    Set Variable    .
    ${tool}    Set Variable    tool.sh
    ${table}    Create Dictionary    a=b
    ${flag}    Stub Flag
    IF    ${flag}
        No Operation
    ELSE
        ${found}    Read Path    ${table}    a
    END
    Run Keyword    ${base}/${tool}

R03b Runtime Branch With A Path Reader Inside The Loop Body
    ${names}    Create List    Red    Blue
    ${table}    Create Dictionary    first=${names}
    FOR    ${color}    IN    @{names}
        ${flag}    Stub Flag
        IF    ${flag}
            Read Path    ${table}    first
        END
        Run Keyword    Step ${color}
    END

*** Keywords ***
Step Red
    No Operation

Step Blue
    No Operation
