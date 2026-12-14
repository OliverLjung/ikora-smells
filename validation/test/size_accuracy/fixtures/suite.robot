*** Settings ***
Resource         actions.resource
Test Setup       Prepare
Test Teardown    Clean Up

*** Test Cases ***
Default Fixtures
    Work

Override Fixtures
    [Setup]    NONE
    [Teardown]    NONE
    Work
