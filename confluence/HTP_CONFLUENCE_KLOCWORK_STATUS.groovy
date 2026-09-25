/******************************************************************************
*
*  (c) 2020 Continental Automotive Systems, Inc., all rights reserved
*
*  All material contained herein is CONTINENTAL CONFIDENTIAL and PROPRIETARY.
*  Any reproduction of this material without written consent from
*  Continental Automotive Systems, Inc. is strictly forbidden.
*
*  Filename:  HTP_CONFLUENCE_KLOCWORK_STATUS.groovy
*
*  Description: Executes confluence_klocwork_status.py in sequence of approved lines
*
*******************************************************************************/
/* groovylint-disable NestedBlockDepth */

Integer timeout_minutes = 25
List projects_to_report = [
    'otp-mdm9x28-2.y',
    'otp-mdm9x50-2.y',
    'otp-imx8-3.y',
    'otp-sa415m-3.y',
    'otp-sa515m-3.y',
    'otp-sa515m-thick-3.y',
]
/* Git */
String credentials = 'f5612192-0817-422a-a13f-db929e0bd784'
String url = 'buic-scm:p1/project/common/telematics-cm'
String devel_branch = (params.DEVEL_BRANCH) ? params.DEVEL_BRANCH : 'jenkins_working'

/* Notification */
String sendto = params.SEND_TO ? params.SEND_TO : '07WWMGTPINT@conti.de'

/* Main execution */
node('confluence') {
    stage('bootstrap') {
        git branch: devel_branch, credentialsId: credentials, url: url
    }

    klocwork.project_map.each { release, value ->
        if (projects_to_report.contains(release)) {
            stage("Publish ${release}") {
                try {
                    timeout(timeout_minutes) {
                        sh "python3 confluence_klocwork_status.py ${value.server} ${value.project} ${release}"
                    }
                } catch (err) {
                    /* Notify the good old people from SysInt */
                    mail to: sendto,
                         subject: "${release} - ${BUILD_TAG} just Failed",
                         body: "Check ${BUILD_URL}"

                    /* Mark the whole execution as failed */
                    currentBuild.result = 'FAILURE'
                } /* try-catch */
            } /* stage */
        } else {
            echo "Project '${release}' pending to be reported"
        } /* projects_to_report */
    }

    step([$class: 'LogParserPublisher',
            failBuildOnError: true,
            projectRulePath: 'config/parsing/confluence',
            unstableOnWarning: true,
            useProjectRule: true,])
}
